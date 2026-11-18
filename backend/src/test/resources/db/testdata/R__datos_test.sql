-- =============================================================================
-- Datos SOLO para tests de escritura (altas, bajas). Una hermandad propia para
-- que estos tests no alteren los datos que usan los tests de lectura.
-- Todo ficticio. Contraseña de los usuarios: Hermanus2026!
-- =============================================================================

INSERT INTO hermandad (id, slug, nombre) VALUES
    ('e0000000-0000-4000-8000-000000000009', 'test-escritura', 'Hermandad de Pruebas de Escritura (TEST)')
ON CONFLICT (id) DO NOTHING;

-- A (1970) se dará de baja en un test: B y C deben subir de número.
-- Z (2015) se usa para probar la doble baja (va detrás de B y C: no les afecta).
INSERT INTO hermano (id, hermandad_id, numero_registro, nombre, apellido1, fecha_alta, fecha_antiguedad) VALUES
    ('e1000000-0000-4000-8000-00000000000a', 'e0000000-0000-4000-8000-000000000009', 1, 'Ana',    'Antiguo', '1970-01-10', '1970-01-10'),
    ('e1000000-0000-4000-8000-00000000000b', 'e0000000-0000-4000-8000-000000000009', 2, 'Bruno',  'Bravo',   '2000-05-05', '2000-05-05'),
    ('e1000000-0000-4000-8000-00000000000c', 'e0000000-0000-4000-8000-000000000009', 3, 'Celia',  'Cruz',    '2010-09-09', '2010-09-09'),
    ('e1000000-0000-4000-8000-00000000000f', 'e0000000-0000-4000-8000-000000000009', 4, 'Zoe',    'Zamora',  '2015-03-03', '2015-03-03')
ON CONFLICT (id) DO NOTHING;

INSERT INTO contador (hermandad_id, clave, ultimo) VALUES
    ('e0000000-0000-4000-8000-000000000009', 'HERMANO', 4)
ON CONFLICT (hermandad_id, clave) DO NOTHING;

INSERT INTO usuario (id, email, password_hash, nombre) VALUES
    ('e2000000-0000-4000-8000-000000000001', 'secretario@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Secretario de pruebas'),
    ('e2000000-0000-4000-8000-000000000002', 'tesorero@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Tesorero de pruebas')
ON CONFLICT (id) DO NOTHING;

INSERT INTO usuario_hermandad (usuario_id, hermandad_id, rol) VALUES
    ('e2000000-0000-4000-8000-000000000001', 'e0000000-0000-4000-8000-000000000009', 'SECRETARIO'),
    ('e2000000-0000-4000-8000-000000000002', 'e0000000-0000-4000-8000-000000000009', 'TESORERO')
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------
-- Hermandad para tests de CUOTAS: 3 hermanos activos y 1 baja.
-- -----------------------------------------------------------------------------
INSERT INTO hermandad (id, slug, nombre) VALUES
    ('f0000000-0000-4000-8000-000000000009', 'test-cuotas', 'Hermandad de Pruebas de Cuotas (TEST)')
ON CONFLICT (id) DO NOTHING;

INSERT INTO hermano (id, hermandad_id, numero_registro, nombre, apellido1, fecha_alta, fecha_antiguedad,
                     estado, fecha_baja, motivo_baja) VALUES
    ('f1000000-0000-4000-8000-000000000001', 'f0000000-0000-4000-8000-000000000009', 1, 'Pedro', 'Primero', '1980-01-01', '1980-01-01', 'ACTIVO', NULL, NULL),
    ('f1000000-0000-4000-8000-000000000002', 'f0000000-0000-4000-8000-000000000009', 2, 'Sara',  'Segunda', '1990-01-01', '1990-01-01', 'ACTIVO', NULL, NULL),
    ('f1000000-0000-4000-8000-000000000003', 'f0000000-0000-4000-8000-000000000009', 3, 'Tomás', 'Tercero', '2000-01-01', '2000-01-01', 'ACTIVO', NULL, NULL),
    ('f1000000-0000-4000-8000-000000000004', 'f0000000-0000-4000-8000-000000000009', 4, 'Berta', 'Baja',    '1985-01-01', '1985-01-01', 'BAJA', '2020-01-01', 'VOLUNTARIA')
ON CONFLICT (id) DO NOTHING;

INSERT INTO contador (hermandad_id, clave, ultimo) VALUES
    ('f0000000-0000-4000-8000-000000000009', 'HERMANO', 4)
ON CONFLICT (hermandad_id, clave) DO NOTHING;

INSERT INTO usuario (id, email, password_hash, nombre) VALUES
    ('f2000000-0000-4000-8000-000000000001', 'tesorero-cuotas@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Tesorero de cuotas'),
    ('f2000000-0000-4000-8000-000000000002', 'secretario-cuotas@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Secretario de cuotas')
ON CONFLICT (id) DO NOTHING;

INSERT INTO usuario_hermandad (usuario_id, hermandad_id, rol) VALUES
    ('f2000000-0000-4000-8000-000000000001', 'f0000000-0000-4000-8000-000000000009', 'TESORERO'),
    ('f2000000-0000-4000-8000-000000000002', 'f0000000-0000-4000-8000-000000000009', 'SECRETARIO')
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------
-- Actas: tipos de cabildo en "test-escritura" y un acta histórica.
-- -----------------------------------------------------------------------------
INSERT INTO tipo_cabildo (id, hermandad_id, nombre) VALUES
    ('e3000000-0000-4000-8000-000000000001', 'e0000000-0000-4000-8000-000000000009', 'Cabildo General'),
    ('e3000000-0000-4000-8000-000000000002', 'e0000000-0000-4000-8000-000000000009', 'Cabildo de Oficiales')
ON CONFLICT (id) DO NOTHING;

INSERT INTO acta (id, hermandad_id, tipo_cabildo_id, fecha, origen, estado, texto_plano) VALUES
    ('e4000000-0000-4000-8000-000000000001', 'e0000000-0000-4000-8000-000000000009', 'e3000000-0000-4000-8000-000000000002',
     '2018-02-02', 'IMPORTADA', 'HISTORICA',
     'Cabildo de Oficiales de 2018. Acuerdo: se aprueba la compra de nuevas túnicas de nazareno.')
ON CONFLICT (id) DO NOTHING;

-- -----------------------------------------------------------------------------
-- Importación del censo: dos hermandades con el censo VACÍO.
--   test-importacion       → solo se valida (nunca se confirma: el censo sigue vacío).
--   test-importacion-alta  → se confirma una importación.
-- -----------------------------------------------------------------------------
INSERT INTO hermandad (id, slug, nombre) VALUES
    ('d0000000-0000-4000-8000-000000000001', 'test-importacion', 'Hermandad de Pruebas de Importación (TEST)'),
    ('d0000000-0000-4000-8000-000000000002', 'test-importacion-alta', 'Hermandad de Pruebas de Altas Importadas (TEST)')
ON CONFLICT (id) DO NOTHING;

INSERT INTO usuario (id, email, password_hash, nombre) VALUES
    ('d2000000-0000-4000-8000-000000000001', 'secretario-importacion@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Secretario de importación'),
    ('d2000000-0000-4000-8000-000000000002', 'secretario-alta@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Secretario de altas importadas'),
    ('d2000000-0000-4000-8000-000000000003', 'tesorero-importacion@test.es',
     '{bcrypt}$2a$10$QSgfSa3WwPVs0BEc5.MQiujX6OiFauBwaQNCYBiUhdUhEYsyMe7G.', 'Tesorero de importación')
ON CONFLICT (id) DO NOTHING;

INSERT INTO usuario_hermandad (usuario_id, hermandad_id, rol) VALUES
    ('d2000000-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000001', 'SECRETARIO'),
    ('d2000000-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000002', 'SECRETARIO'),
    ('d2000000-0000-4000-8000-000000000003', 'd0000000-0000-4000-8000-000000000001', 'TESORERO')
ON CONFLICT DO NOTHING;
