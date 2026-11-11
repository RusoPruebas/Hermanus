-- =============================================================================
-- V1__esquema_inicial.sql  ·  Hermanus · Gestión de Hermandades y Cofradías (MVP)
-- PostgreSQL 16+  ·  Migración Flyway (vale igual con cualquier otra herramienta)
--
-- Convenciones:
--   * Todas las tablas de negocio llevan hermandad_id (tenant) y RLS.
--   * Las FK entre tablas de negocio son COMPUESTAS (hermandad_id, x_id): la BD
--     impide que un recibo de la hermandad A apunte a un hermano de la B.
--   * Enumerados como text + CHECK (más fácil de evolucionar que CREATE TYPE ENUM
--     y se mapea directo con @Enumerated(STRING) / enums de TypeScript).
--   * Columnas *_cifrado: AES-256-GCM hecho en la aplicación (la clave nunca
--     llega a la BD). *_hash: HMAC-SHA256 para búsquedas exactas y unicidad.
-- =============================================================================

CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- unaccent() no es IMMUTABLE; este envoltorio permite usarlo en índices y
-- columnas generadas (búsqueda "Garcia" encuentra "García").
CREATE FUNCTION f_unaccent(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
AS $$ SELECT public.unaccent('public.unaccent'::regdictionary, $1) $$;

-- Configuración de búsqueda a texto completo: español + sin tildes.
CREATE TEXT SEARCH CONFIGURATION es_unaccent (COPY = spanish);
ALTER TEXT SEARCH CONFIGURATION es_unaccent
    ALTER MAPPING FOR hword, hword_part, word WITH unaccent, spanish_stem;

-- Tenant activo de la transacción. La aplicación ejecuta al inicio de cada
-- transacción:  SELECT set_config('app.hermandad_id', :id, true);
-- Si no se ha fijado devuelve NULL y las políticas RLS no dejan ver nada
-- (falla cerrado).
CREATE FUNCTION current_hermandad() RETURNS uuid
    LANGUAGE sql STABLE
AS $$ SELECT nullif(current_setting('app.hermandad_id', true), '')::uuid $$;


-- =============================================================================
-- 1. PLATAFORMA: hermandades (tenants), módulos y usuarios
-- =============================================================================

CREATE TABLE hermandad (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    slug                text NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]{3,50}$'),
    nombre              text NOT NULL,          -- nombre canónico completo
    nombre_corto        text,
    cif                 text,
    sede                text,                   -- parroquia / capilla
    escudo_storage_key  text,                   -- imagen en el almacenamiento de objetos
    -- Plantilla de actas, umbral de morosidad, textos de recibo...
    config              jsonb NOT NULL DEFAULT '{}'::jsonb,
    activa              boolean NOT NULL DEFAULT true,
    creado_en           timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE hermandad_modulo (
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    modulo        text NOT NULL CHECK (modulo IN ('CENSO', 'CUOTAS', 'ACTAS')),
    activo        boolean NOT NULL DEFAULT true,
    PRIMARY KEY (hermandad_id, modulo)
);

-- Usuario global: una persona puede pertenecer a varias hermandades.
CREATE TABLE usuario (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email               text NOT NULL,
    password_hash       text NOT NULL,          -- Argon2id / bcrypt, nunca la contraseña
    nombre              text NOT NULL,
    activo              boolean NOT NULL DEFAULT true,
    -- Gestiona altas de hermandades; NO tiene acceso a sus datos (ver RLS).
    es_admin_plataforma boolean NOT NULL DEFAULT false,
    ultimo_acceso       timestamptz,
    creado_en           timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_usuario_email ON usuario (lower(email));

-- Rol del usuario dentro de UNA hermandad. El rol es funcional (qué puede
-- hacer); "cargo" es el nombre que se imprime en las actas (p. ej. "Mayordomo 1º").
CREATE TABLE usuario_hermandad (
    usuario_id    uuid NOT NULL REFERENCES usuario(id),
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    rol           text NOT NULL CHECK (rol IN ('HERMANO_MAYOR', 'SECRETARIO', 'TESORERO', 'JUNTA')),
    cargo         text,
    activo        boolean NOT NULL DEFAULT true,
    desde         date NOT NULL DEFAULT current_date,
    hasta         date,
    PRIMARY KEY (usuario_id, hermandad_id),
    CHECK (hasta IS NULL OR hasta >= desde)
);

-- Contadores sin huecos por hermandad (nº de registro, nº de recibo por año...).
-- Uso (bloquea la fila hasta el commit; si hay rollback no se pierde número):
--   INSERT INTO contador (hermandad_id, clave, ultimo) VALUES (:h, 'RECIBO-2026', 1)
--   ON CONFLICT (hermandad_id, clave) DO UPDATE SET ultimo = contador.ultimo + 1
--   RETURNING ultimo;
CREATE TABLE contador (
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    clave         text NOT NULL,
    ultimo        integer NOT NULL CHECK (ultimo >= 0),
    PRIMARY KEY (hermandad_id, clave)
);


-- =============================================================================
-- 2. CENSO
-- =============================================================================

-- Todos los hermanos activos pagan la misma cuota (no hay categorías ni exentos
-- en el MVP). Si una hermandad los necesitara: una migración añade cuota_id a hermano.
CREATE TABLE cuota (
    id            uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    nombre        text NOT NULL,                -- "Cuota anual", "Cuota semestral"
    importe       numeric(10,2) NOT NULL CHECK (importe >= 0),
    periodicidad  text NOT NULL CHECK (periodicidad IN ('ANUAL', 'SEMESTRAL', 'TRIMESTRAL', 'MENSUAL')),
    activa        boolean NOT NULL DEFAULT true,
    UNIQUE (hermandad_id, id),
    UNIQUE (hermandad_id, nombre)
);

CREATE TABLE hermano (
    id                  uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id        uuid NOT NULL REFERENCES hermandad(id),

    -- Nº de registro: se asigna en el alta, es inmutable y nunca se reutiliza.
    -- En la importación conserva el número/orden del libro antiguo.
    -- El "número de hermano" NO se guarda: se calcula (vista v_hermano).
    numero_registro     integer NOT NULL CHECK (numero_registro > 0),

    nombre              text NOT NULL,
    apellido1           text NOT NULL,
    apellido2           text,
    fecha_nacimiento    date,

    -- Datos de identificación y contacto cifrados en la aplicación.
    dni_cifrado         bytea,
    dni_hash            bytea,   -- HMAC(clave_hermandad, dni normalizado)
    email_cifrado           bytea,
    telefono_movil_cifrado  bytea,
    telefono_fijo_cifrado   bytea,   -- muchos hermanos mayores solo tienen fijo
    direccion_cifrada       bytea,   -- JSON {calle, cp, localidad, provincia}

    -- Referencia al libro de registro de hermanos en papel (histórico).
    libro_registro      text,
    folio_registro      text,
    orden_registro      text,

    fecha_alta          date NOT NULL,   -- fecha real de inscripción
    fecha_antiguedad    date NOT NULL,   -- la que ordena el nº de hermano (por defecto = fecha_alta)

    -- Representante legal (obligatorio en la app si el hermano tiene < 14 años;
    -- no puede ser CHECK porque la edad cambia con el tiempo). Si el representante
    -- también es hermano, se enlaza su ficha.
    representante_nombre            text,
    representante_relacion          text CHECK (representante_relacion IN ('PADRE', 'MADRE', 'TUTOR_LEGAL')),
    representante_dni_cifrado       bytea,
    representante_contacto_cifrado  bytea,   -- JSON {email, telefono}
    representante_hermano_id        uuid,

    estado              text NOT NULL DEFAULT 'ACTIVO' CHECK (estado IN ('ACTIVO', 'BAJA')),
    fecha_baja          date,
    motivo_baja         text CHECK (motivo_baja IN ('VOLUNTARIA', 'FALLECIMIENTO', 'IMPAGO', 'EXPULSION', 'OTRO')),

    observaciones       text,
    nombre_busqueda     text GENERATED ALWAYS AS (
                            f_unaccent(lower(nombre || ' ' || apellido1 || ' ' || coalesce(apellido2, '')))
                        ) STORED,
    version             integer NOT NULL DEFAULT 0,   -- bloqueo optimista
    creado_en           timestamptz NOT NULL DEFAULT now(),
    actualizado_en      timestamptz NOT NULL DEFAULT now(),

    UNIQUE (hermandad_id, id),
    UNIQUE (hermandad_id, numero_registro),
    FOREIGN KEY (hermandad_id, representante_hermano_id) REFERENCES hermano (hermandad_id, id),
    CONSTRAINT ck_hermano_representante CHECK (
        representante_hermano_id IS NULL OR representante_hermano_id <> id),
    CONSTRAINT ck_hermano_baja_coherente CHECK (
        (estado = 'ACTIVO' AND fecha_baja IS NULL AND motivo_baja IS NULL) OR
        (estado = 'BAJA'   AND fecha_baja IS NOT NULL AND motivo_baja IS NOT NULL)
    ),
    CONSTRAINT ck_hermano_fechas CHECK (
        (fecha_baja IS NULL OR fecha_baja >= fecha_alta) AND
        (fecha_nacimiento IS NULL OR fecha_nacimiento <= fecha_alta)
    ),
    CONSTRAINT ck_hermano_dni CHECK ((dni_cifrado IS NULL) = (dni_hash IS NULL))
);
-- Un mismo DNI no puede estar dos veces en la misma hermandad (los menores pueden no tenerlo).
CREATE UNIQUE INDEX ux_hermano_dni ON hermano (hermandad_id, dni_hash) WHERE dni_hash IS NOT NULL;
-- Búsqueda tolerante a tildes y a fragmentos ("garc per").
CREATE INDEX ix_hermano_nombre_trgm ON hermano USING gin (nombre_busqueda gin_trgm_ops);
-- Soporta el cálculo del nº de hermano.
CREATE INDEX ix_hermano_antiguedad ON hermano (hermandad_id, fecha_antiguedad, numero_registro)
    WHERE estado = 'ACTIVO';

-- Historial de altas, bajas y readmisiones (memoria anual de secretaría).
CREATE TABLE hermano_movimiento (
    id            uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    hermano_id    uuid NOT NULL,
    tipo          text NOT NULL CHECK (tipo IN ('ALTA', 'BAJA', 'READMISION')),
    fecha         date NOT NULL,
    motivo        text CHECK (motivo IN ('VOLUNTARIA', 'FALLECIMIENTO', 'IMPAGO', 'EXPULSION', 'OTRO')),
    observaciones text,
    usuario_id    uuid REFERENCES usuario(id),
    creado_en     timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (hermandad_id, hermano_id) REFERENCES hermano (hermandad_id, id),
    CHECK ((tipo = 'BAJA') = (motivo IS NOT NULL))
);
CREATE INDEX ix_movimiento_hermano ON hermano_movimiento (hermandad_id, hermano_id, fecha);

-- Número de hermano = posición entre los ACTIVOS por antigüedad; empate -> nº de registro.
-- Siempre coherente: una baja "recalcula" sola los números posteriores.
-- security_invoker: la vista respeta el RLS de quien consulta (sin esto lo saltaría).
CREATE VIEW v_hermano WITH (security_invoker = true) AS
SELECT h.*,
       n.numero_hermano,
       date_part('year', age(current_date, h.fecha_antiguedad))::int AS anios_antiguedad
FROM hermano h
LEFT JOIN (
    SELECT id,
           row_number() OVER (PARTITION BY hermandad_id
                              ORDER BY fecha_antiguedad, numero_registro)::int AS numero_hermano
    FROM hermano
    WHERE estado = 'ACTIVO'
) n ON n.id = h.id;


-- =============================================================================
-- 3. CUOTAS Y RECIBOS
-- =============================================================================

-- Una emisión = "generar los recibos de la cuota X para el periodo Y".
CREATE TABLE emision (
    id                 uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id       uuid NOT NULL REFERENCES hermandad(id),
    cuota_id           uuid NOT NULL,
    periodo            text NOT NULL CHECK (periodo ~ '^\d{4}(-(S[12]|T[1-4]|(0[1-9]|1[0-2])))?$'),
    fecha_emision      date NOT NULL,
    fecha_vencimiento  date NOT NULL,
    importe            numeric(10,2) NOT NULL CHECK (importe >= 0),  -- copia: si la cuota sube, lo emitido no cambia
    creado_por         uuid REFERENCES usuario(id),
    creado_en          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (hermandad_id, id),
    UNIQUE (hermandad_id, cuota_id, periodo),   -- no se puede emitir dos veces el mismo periodo
    FOREIGN KEY (hermandad_id, cuota_id) REFERENCES cuota (hermandad_id, id),
    CHECK (fecha_vencimiento >= fecha_emision)
);

CREATE TABLE recibo (
    id                      uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id            uuid NOT NULL REFERENCES hermandad(id),
    emision_id              uuid NOT NULL,
    hermano_id              uuid NOT NULL,
    numero                  text NOT NULL,            -- '2026/000123' (tabla contador)
    importe                 numeric(10,2) NOT NULL CHECK (importe >= 0),
    estado                  text NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'PAGADO', 'ANULADO')),
    fecha_pago              date,
    metodo_pago             text CHECK (metodo_pago IN ('EFECTIVO', 'TRANSFERENCIA', 'DOMICILIACION', 'BIZUM', 'OTRO')),
    motivo_anulacion        text,
    -- Un recibo es un documento: se congela cómo era al emitirse.
    titular_nombre          text NOT NULL,
    numero_hermano_emision  integer,
    registrado_por          uuid REFERENCES usuario(id),
    version                 integer NOT NULL DEFAULT 0,
    creado_en               timestamptz NOT NULL DEFAULT now(),
    actualizado_en          timestamptz NOT NULL DEFAULT now(),
    UNIQUE (hermandad_id, numero),
    UNIQUE (emision_id, hermano_id),          -- regenerar una emisión es idempotente
    FOREIGN KEY (hermandad_id, emision_id) REFERENCES emision (hermandad_id, id),
    FOREIGN KEY (hermandad_id, hermano_id) REFERENCES hermano (hermandad_id, id),
    CONSTRAINT ck_recibo_pago CHECK (
        (estado = 'PAGADO'  AND fecha_pago IS NOT NULL AND metodo_pago IS NOT NULL) OR
        (estado <> 'PAGADO' AND fecha_pago IS NULL)
    ),
    CONSTRAINT ck_recibo_anulacion CHECK ((estado = 'ANULADO') = (motivo_anulacion IS NOT NULL))
);
CREATE INDEX ix_recibo_hermano ON recibo (hermandad_id, hermano_id);
CREATE INDEX ix_recibo_pendiente ON recibo (hermandad_id, emision_id) WHERE estado = 'PENDIENTE';

-- Deuda vencida por hermano. Quién es "moroso" (p. ej. >= 2 recibos) lo decide
-- la configuración de cada hermandad, no la BD.
CREATE VIEW v_deuda_hermano WITH (security_invoker = true) AS
SELECT r.hermandad_id,
       r.hermano_id,
       count(*)                  AS recibos_vencidos,
       sum(r.importe)            AS deuda,
       min(e.fecha_vencimiento)  AS vencido_desde
FROM recibo r
JOIN emision e ON e.hermandad_id = r.hermandad_id AND e.id = r.emision_id
WHERE r.estado = 'PENDIENTE'
  AND e.fecha_vencimiento < current_date
GROUP BY r.hermandad_id, r.hermano_id;


-- =============================================================================
-- 4. ACTAS Y DOCUMENTOS
-- =============================================================================

-- Cada hermandad llama a sus órganos a su manera ("Cabildo de Oficiales",
-- "Junta de Gobierno", "Cabildo de Salida"...), por eso es tabla y no CHECK.
CREATE TABLE tipo_cabildo (
    id            uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    nombre        text NOT NULL,
    activo        boolean NOT NULL DEFAULT true,
    UNIQUE (hermandad_id, id),
    UNIQUE (hermandad_id, nombre)
);

CREATE TABLE acta (
    id                uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id      uuid NOT NULL REFERENCES hermandad(id),
    tipo_cabildo_id   uuid NOT NULL,
    numero            text,                       -- NULL en importadas si no constaba
    titulo            text,
    fecha             date NOT NULL,
    hora_inicio       time,
    hora_fin          time,
    lugar             text,
    convocatoria      text CHECK (convocatoria IN ('PRIMERA', 'SEGUNDA')),
    num_asistentes    integer CHECK (num_asistentes >= 0),
    origen            text NOT NULL CHECK (origen IN ('NATIVA', 'IMPORTADA')),
    -- HISTORICA = importada de Word; FIRMADA = ya no se puede tocar (trigger abajo).
    estado            text NOT NULL CHECK (estado IN ('BORRADOR', 'PENDIENTE_FIRMA', 'FIRMADA', 'HISTORICA')),
    -- Fuente única de búsqueda: texto extraído del .docx o texto renderizado de un acta nativa.
    texto_plano       text NOT NULL DEFAULT '',
    busqueda          tsvector GENERATED ALWAYS AS (
                          to_tsvector('es_unaccent', coalesce(titulo, '') || ' ' || texto_plano)
                      ) STORED,
    firmada_en        timestamptz,
    creado_por        uuid REFERENCES usuario(id),
    version           integer NOT NULL DEFAULT 0,
    creado_en         timestamptz NOT NULL DEFAULT now(),
    actualizado_en    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (hermandad_id, id),
    FOREIGN KEY (hermandad_id, tipo_cabildo_id) REFERENCES tipo_cabildo (hermandad_id, id),
    CHECK ((origen = 'IMPORTADA') = (estado = 'HISTORICA')),
    CHECK ((estado = 'FIRMADA') = (firmada_en IS NOT NULL))
);
CREATE UNIQUE INDEX ux_acta_numero ON acta (hermandad_id, numero) WHERE numero IS NOT NULL;
CREATE INDEX ix_acta_busqueda ON acta USING gin (busqueda);
CREATE INDEX ix_acta_fecha ON acta (hermandad_id, fecha DESC);
CREATE INDEX ix_acta_tipo ON acta (hermandad_id, tipo_cabildo_id, fecha DESC);

CREATE TABLE acta_asistente (
    id            uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    acta_id       uuid NOT NULL,
    hermano_id    uuid,                 -- opcional: puede asistir alguien sin ficha (consiliario)
    nombre        text NOT NULL,        -- copia: el acta no cambia si cambia la ficha
    cargo         text,
    orden         integer NOT NULL,
    FOREIGN KEY (hermandad_id, acta_id) REFERENCES acta (hermandad_id, id) ON DELETE CASCADE,
    FOREIGN KEY (hermandad_id, hermano_id) REFERENCES hermano (hermandad_id, id),
    UNIQUE (acta_id, orden)
);

-- Orden del día: cada punto con su desarrollo y, si lo hay, su acuerdo.
CREATE TABLE acta_punto (
    id            uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id  uuid NOT NULL REFERENCES hermandad(id),
    acta_id       uuid NOT NULL,
    orden         integer NOT NULL CHECK (orden > 0),
    titulo        text NOT NULL,
    desarrollo    text,
    acuerdo       text,
    FOREIGN KEY (hermandad_id, acta_id) REFERENCES acta (hermandad_id, id) ON DELETE CASCADE,
    UNIQUE (acta_id, orden)
);

-- Ficheros: el binario va al almacenamiento de objetos (S3 compatible, en la UE);
-- aquí solo metadatos y el hash para demostrar que el PDF firmado no se ha alterado.
CREATE TABLE documento (
    id              uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id    uuid NOT NULL REFERENCES hermandad(id),
    acta_id         uuid,
    tipo            text NOT NULL CHECK (tipo IN ('ACTA_DOCX_ORIGINAL', 'ACTA_PDF_GENERADO', 'ACTA_PDF_FIRMADO')),
    nombre_original text NOT NULL,
    mime            text NOT NULL,
    tamano_bytes    bigint NOT NULL CHECK (tamano_bytes > 0),
    sha256          bytea NOT NULL CHECK (octet_length(sha256) = 32),
    storage_key     text NOT NULL UNIQUE,     -- '{hermandad_id}/actas/{uuid}.pdf'
    subido_por      uuid REFERENCES usuario(id),
    subido_en       timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (hermandad_id, acta_id) REFERENCES acta (hermandad_id, id)
);
CREATE UNIQUE INDEX ux_documento_firmado ON documento (acta_id) WHERE tipo = 'ACTA_PDF_FIRMADO';

-- Un acta firmada es inmutable (en la vida real se corrige con una diligencia,
-- no editando). Segunda barrera además de la comprobación en el servicio.
CREATE FUNCTION fn_acta_firmada_inmutable() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF OLD.estado = 'FIRMADA' THEN
        RAISE EXCEPTION 'El acta % está firmada y no puede modificarse ni borrarse', OLD.id
            USING ERRCODE = 'check_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER tg_acta_firmada_inmutable
    BEFORE UPDATE OR DELETE ON acta
    FOR EACH ROW EXECUTE FUNCTION fn_acta_firmada_inmutable();


-- =============================================================================
-- 5. IMPORTACIÓN (staging: analizar -> revisar informe -> confirmar)
-- =============================================================================

CREATE TABLE importacion (
    id             uuid NOT NULL DEFAULT gen_random_uuid() PRIMARY KEY,
    hermandad_id   uuid NOT NULL REFERENCES hermandad(id),
    tipo           text NOT NULL CHECK (tipo IN ('CENSO', 'ACTAS')),
    formato        text NOT NULL CHECK (formato IN ('ACCESS', 'XLSX', 'CSV', 'DOCX')),
    estado         text NOT NULL DEFAULT 'ANALIZADA'
                       CHECK (estado IN ('ANALIZADA', 'CONFIRMADA', 'CANCELADA', 'CADUCADA')),
    nombre_fichero text NOT NULL,
    mapeo          jsonb NOT NULL DEFAULT '{}'::jsonb,  -- columna origen -> campo destino
    resumen        jsonb NOT NULL DEFAULT '{}'::jsonb,  -- {total, validas, avisos, errores}
    creado_por     uuid NOT NULL REFERENCES usuario(id),
    creado_en      timestamptz NOT NULL DEFAULT now(),
    confirmada_en  timestamptz,
    -- Minimización RGPD: las filas en staging se borran al caducar.
    caduca_en      timestamptz NOT NULL DEFAULT now() + interval '7 days',
    UNIQUE (hermandad_id, id)
);

CREATE TABLE importacion_fila (
    importacion_id  uuid NOT NULL,
    hermandad_id    uuid NOT NULL REFERENCES hermandad(id),
    num_fila        integer NOT NULL,
    datos_cifrados  bytea NOT NULL,             -- JSON {origen, normalizado}, cifrado
    resultado       text NOT NULL CHECK (resultado IN ('VALIDA', 'AVISO', 'ERROR')),
    -- [{campo, codigo, mensaje}] SIN valores personales: se muestran descifrando al ver el informe.
    incidencias     jsonb NOT NULL DEFAULT '[]'::jsonb,
    hermano_id      uuid,                        -- rellenado al confirmar
    PRIMARY KEY (importacion_id, num_fila),
    FOREIGN KEY (hermandad_id, importacion_id) REFERENCES importacion (hermandad_id, id) ON DELETE CASCADE,
    FOREIGN KEY (hermandad_id, hermano_id) REFERENCES hermano (hermandad_id, id)
);


-- =============================================================================
-- 6. REGISTRO DE AUDITORÍA (solo inserción)
-- =============================================================================

CREATE TABLE registro_auditoria (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    hermandad_id  uuid REFERENCES hermandad(id),   -- NULL en eventos de plataforma (login)
    usuario_id    uuid REFERENCES usuario(id),
    ocurrido_en   timestamptz NOT NULL DEFAULT now(),
    accion        text NOT NULL CHECK (accion IN (
                      'LOGIN', 'LOGIN_FALLIDO', 'LOGOUT', 'CONSULTA', 'CREACION', 'MODIFICACION',
                      'BAJA', 'BORRADO', 'EXPORTACION', 'DESCARGA', 'IMPORTACION', 'CAMBIO_PERMISOS')),
    entidad       text,            -- 'HERMANO', 'RECIBO', 'ACTA'...
    entidad_id    uuid,
    -- Nombres de campos modificados, filtros de búsqueda, nº de filas exportadas...
    -- Nunca valores sensibles en claro (si no, el log se convierte en otra copia del censo).
    detalle       jsonb NOT NULL DEFAULT '{}'::jsonb,
    ip            inet,
    user_agent    text
);
CREATE INDEX ix_auditoria_hermandad_fecha ON registro_auditoria (hermandad_id, ocurrido_en DESC);
CREATE INDEX ix_auditoria_entidad ON registro_auditoria (hermandad_id, entidad, entidad_id);


-- =============================================================================
-- 7. AISLAMIENTO MULTI-TENANT CON ROW-LEVEL SECURITY
--    La aplicación se conecta con un rol SIN BYPASSRLS y que NO es propietario
--    de las tablas (las migraciones usan otro rol). Así RLS siempre aplica.
-- =============================================================================

DO $$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'hermandad_modulo', 'contador', 'cuota', 'hermano', 'hermano_movimiento',
        'emision', 'recibo', 'tipo_cabildo', 'acta', 'acta_asistente', 'acta_punto',
        'documento', 'importacion', 'importacion_fila'
    ] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format(
            'CREATE POLICY p_aislamiento ON %I
                 USING (hermandad_id = current_hermandad())
                 WITH CHECK (hermandad_id = current_hermandad())', t);
    END LOOP;
END
$$;

-- La auditoría admite eventos sin hermandad (login), pero cada hermandad solo lee los suyos.
ALTER TABLE registro_auditoria ENABLE ROW LEVEL SECURITY;
CREATE POLICY p_auditoria_lectura ON registro_auditoria FOR SELECT
    USING (hermandad_id = current_hermandad());
CREATE POLICY p_auditoria_insercion ON registro_auditoria FOR INSERT
    WITH CHECK (hermandad_id IS NULL OR hermandad_id = current_hermandad());

-- Permisos del rol de ejecución. El rol se crea fuera de las migraciones
-- (script de init de Docker / panel del proveedor), p. ej.:
--   CREATE ROLE app_runtime LOGIN PASSWORD '...' NOBYPASSRLS;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'app_runtime') THEN
        GRANT USAGE ON SCHEMA public TO app_runtime;
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA public TO app_runtime;
        -- Borrado físico solo donde tiene sentido (los hermanos se dan de BAJA, no se borran).
        GRANT DELETE ON acta, acta_asistente, acta_punto, documento,
                        importacion, importacion_fila, hermandad_modulo TO app_runtime;
        -- Auditoría: solo insertar y leer, nunca modificar ni borrar.
        REVOKE UPDATE, DELETE ON registro_auditoria FROM app_runtime;
        GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO app_runtime;
    END IF;
END
$$;
