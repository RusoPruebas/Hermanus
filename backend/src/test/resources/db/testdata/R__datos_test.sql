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
