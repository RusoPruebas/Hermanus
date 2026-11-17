-- =============================================================================
-- Datos de DEMOSTRACIÓN. Todo es FICTICIO: hermandades y personas inventadas.
-- Migración "repetible" (R__): Flyway la vuelve a ejecutar si cambia su
-- contenido. Por eso es idempotente (ON CONFLICT DO NOTHING).
-- Solo se carga con el perfil "dev" (ver application-dev.yaml).
-- =============================================================================

INSERT INTO hermandad (id, slug, nombre, nombre_corto, sede) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'demo-ejemplo',
     'Hermandad Sacramental del Santísimo Ejemplo (DEMO)', 'Hdad. del Ejemplo', 'Parroquia de San Ficticio'),
    ('b0000000-0000-4000-8000-000000000002', 'demo-prueba',
     'Cofradía de Nuestra Señora de la Prueba (DEMO)', 'Cofradía de la Prueba', 'Capilla de la Prueba')
ON CONFLICT (id) DO NOTHING;

INSERT INTO hermandad_modulo (hermandad_id, modulo)
SELECT h.id, m.modulo
FROM (VALUES ('a0000000-0000-4000-8000-000000000001'::uuid),
             ('b0000000-0000-4000-8000-000000000002'::uuid)) AS h(id)
CROSS JOIN (VALUES ('CENSO'), ('CUOTAS'), ('ACTAS')) AS m(modulo)
ON CONFLICT DO NOTHING;

-- Hermandad del Ejemplo: 12 hermanos, 2 bajas y un empate de fecha de alta
-- (registros 2 y 3, mismo día: desempata el nº de registro).
INSERT INTO hermano (hermandad_id, numero_registro, nombre, apellido1, apellido2,
                     fecha_alta, fecha_antiguedad, estado, fecha_baja, motivo_baja,
                     libro_registro, folio_registro, orden_registro) VALUES
    ('a0000000-0000-4000-8000-000000000001',  1, 'Manuel',    'Ortega',    'Vidal',   '1962-04-15', '1962-04-15', 'BAJA',   '2019-11-02', 'FALLECIMIENTO', '1', '12', '45'),
    ('a0000000-0000-4000-8000-000000000001',  2, 'Carmen',    'Serrano',   'Molina',  '1968-03-01', '1968-03-01', 'ACTIVO', NULL, NULL,                '1', '30', '112'),
    ('a0000000-0000-4000-8000-000000000001',  3, 'Antonio',   'Delgado',   'Ruiz',    '1968-03-01', '1968-03-01', 'ACTIVO', NULL, NULL,                '1', '30', '113'),
    ('a0000000-0000-4000-8000-000000000001',  4, 'Dolores',   'Castillo',  NULL,      '1975-09-20', '1975-09-20', 'ACTIVO', NULL, NULL,                '2', '4',  '8'),
    ('a0000000-0000-4000-8000-000000000001',  5, 'Francisco', 'Moreno',    'Gil',     '1983-02-11', '1983-02-11', 'ACTIVO', NULL, NULL,                '2', '51', '190'),
    ('a0000000-0000-4000-8000-000000000001',  6, 'Rosario',   'Navarro',   'Pastor',  '1991-05-30', '1991-05-30', 'BAJA',   '2024-01-15', 'VOLUNTARIA',    NULL, NULL, NULL),
    ('a0000000-0000-4000-8000-000000000001',  7, 'José Luis', 'Romero',    'Cano',    '1996-10-05', '1996-10-05', 'ACTIVO', NULL, NULL,                NULL, NULL, NULL),
    ('a0000000-0000-4000-8000-000000000001',  8, 'María',     'Iglesias',  'Prieto',  '2003-03-18', '2003-03-18', 'ACTIVO', NULL, NULL,                NULL, NULL, NULL),
    ('a0000000-0000-4000-8000-000000000001',  9, 'Javier',    'Rubio',     'Lozano',  '2010-06-22', '2010-06-22', 'ACTIVO', NULL, NULL,                NULL, NULL, NULL),
    ('a0000000-0000-4000-8000-000000000001', 10, 'Lucía',     'Marín',     'Herrera', '2015-12-08', '2015-12-08', 'ACTIVO', NULL, NULL,                NULL, NULL, NULL),
    ('a0000000-0000-4000-8000-000000000001', 11, 'Pablo',     'Garrido',   'Soto',    '2021-02-27', '2021-02-27', 'ACTIVO', NULL, NULL,                NULL, NULL, NULL),
    ('a0000000-0000-4000-8000-000000000001', 12, 'Elena',     'Benítez',   'Campos',  '2024-03-10', '2024-03-10', 'ACTIVO', NULL, NULL,                NULL, NULL, NULL)
ON CONFLICT (hermandad_id, numero_registro) DO NOTHING;

-- Cofradía de la Prueba: 4 hermanos. No deben verse NUNCA desde la otra hermandad.
INSERT INTO hermano (hermandad_id, numero_registro, nombre, apellido1, apellido2,
                     fecha_alta, fecha_antiguedad) VALUES
    ('b0000000-0000-4000-8000-000000000002', 1, 'Ángel',    'Fuentes',  'Reyes',   '1979-04-02', '1979-04-02'),
    ('b0000000-0000-4000-8000-000000000002', 2, 'Inmaculada', 'Vega',   'Santos',  '1988-07-14', '1988-07-14'),
    ('b0000000-0000-4000-8000-000000000002', 3, 'Rafael',   'Cabrera',  NULL,      '2007-11-30', '2007-11-30'),
    ('b0000000-0000-4000-8000-000000000002', 4, 'Teresa',   'Domínguez','León',    '2019-09-09', '2019-09-09')
ON CONFLICT (hermandad_id, numero_registro) DO NOTHING;

-- El próximo alta de cada hermandad recibirá el siguiente nº de registro.
INSERT INTO contador (hermandad_id, clave, ultimo) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'HERMANO', 12),
    ('b0000000-0000-4000-8000-000000000002', 'HERMANO', 4)
ON CONFLICT (hermandad_id, clave) DO UPDATE SET ultimo = GREATEST(contador.ultimo, EXCLUDED.ultimo);

-- -----------------------------------------------------------------------------
-- Usuarios de DEMOSTRACIÓN. Contraseña de todos: Hermanus2026!
-- (hash BCrypt; el prefijo {bcrypt} indica el algoritmo a Spring Security)
-- -----------------------------------------------------------------------------
INSERT INTO usuario (id, email, password_hash, nombre) VALUES
    ('c0000000-0000-4000-8000-000000000001', 'secretario@demo.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Carmen Serrano (demo)'),
    ('c0000000-0000-4000-8000-000000000002', 'tesorero@demo.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Javier Rubio (demo)'),
    ('c0000000-0000-4000-8000-000000000003', 'hermanomayor@demo.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Ángel Fuentes (demo)')
ON CONFLICT (id) DO NOTHING;

INSERT INTO usuario_hermandad (usuario_id, hermandad_id, rol, cargo) VALUES
    -- Secretaria de la Hermandad del Ejemplo.
    ('c0000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'SECRETARIO',    'Secretaria 1ª'),
    -- Tesorero en una hermandad y vocal (JUNTA, sin acceso al censo) en la otra:
    -- sirve para ver el selector de hermandad y un 403 por rol.
    ('c0000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000001', 'TESORERO',      'Mayordomo 1º'),
    ('c0000000-0000-4000-8000-000000000002', 'b0000000-0000-4000-8000-000000000002', 'JUNTA',         'Vocal de Caridad'),
    -- Hermano Mayor de la Cofradía de la Prueba.
    ('c0000000-0000-4000-8000-000000000003', 'b0000000-0000-4000-8000-000000000002', 'HERMANO_MAYOR', 'Hermano Mayor')
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------
-- Tipos de cabildo y actas históricas de DEMOSTRACIÓN (texto inventado).
-- Las históricas simulan actas antiguas importadas de Word.
-- -----------------------------------------------------------------------------
INSERT INTO tipo_cabildo (id, hermandad_id, nombre) VALUES
    ('ca000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'Cabildo General Ordinario'),
    ('ca000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000001', 'Cabildo General Extraordinario'),
    ('ca000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000001', 'Cabildo de Oficiales'),
    ('ca000000-0000-4000-8000-000000000011', 'b0000000-0000-4000-8000-000000000002', 'Cabildo General'),
    ('ca000000-0000-4000-8000-000000000012', 'b0000000-0000-4000-8000-000000000002', 'Junta de Gobierno')
ON CONFLICT (id) DO NOTHING;

INSERT INTO acta (id, hermandad_id, tipo_cabildo_id, numero, titulo, fecha, lugar, origen, estado, texto_plano) VALUES
    ('ac000000-0000-4000-8000-000000000001', 'a0000000-0000-4000-8000-000000000001', 'ca000000-0000-4000-8000-000000000003',
     NULL, 'Cabildo de Oficiales de marzo', '2019-03-10', 'Casa Hermandad', 'IMPORTADA', 'HISTORICA',
     'Cabildo de Oficiales celebrado el 10 de marzo de 2019 en la Casa Hermandad. 1. Lectura y aprobación del acta anterior. Se aprueba por unanimidad. 2. Estado del paso de misterio. El Mayordomo informa del deterioro del dorado del canasto. Acuerdo: se aprueba solicitar presupuestos para la restauración del paso de misterio. 3. Ruegos y preguntas. No hay.'),
    ('ac000000-0000-4000-8000-000000000002', 'a0000000-0000-4000-8000-000000000001', 'ca000000-0000-4000-8000-000000000001',
     NULL, 'Cabildo General de Cuentas', '2021-06-20', 'Parroquia de San Ficticio', 'IMPORTADA', 'HISTORICA',
     'Cabildo General Ordinario celebrado el 20 de junio de 2021. 1. Aprobación de las cuentas del ejercicio. El Mayordomo presenta las cuentas, que se aprueban por mayoría. 2. Presupuesto de la restauración. Se presenta el presupuesto del taller para la restauración del canasto del paso. Acuerdo: se aprueba el presupuesto y su financiación en tres ejercicios. 3. Cuota de hermano. Acuerdo: la cuota anual se mantiene sin cambios.'),
    ('ac000000-0000-4000-8000-000000000003', 'a0000000-0000-4000-8000-000000000001', 'ca000000-0000-4000-8000-000000000002',
     NULL, 'Cabildo de Elecciones', '2023-11-12', 'Casa Hermandad', 'IMPORTADA', 'HISTORICA',
     'Cabildo General Extraordinario de Elecciones celebrado el 12 de noviembre de 2023. 1. Constitución de la mesa electoral. 2. Votación de la única candidatura presentada. Acuerdo: queda elegida la nueva Junta de Gobierno para los próximos cuatro años. 3. Toma de posesión, que se celebrará tras la confirmación de la autoridad eclesiástica.')
ON CONFLICT (id) DO NOTHING;
