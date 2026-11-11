-- Prueba manual del esquema. Se ejecuta como app_runtime (el rol de la app).
-- Todo va dentro de una transacción que termina en ROLLBACK: puedes lanzarla
-- tantas veces como quieras sin dejar datos. Todos los datos son FICTICIOS.

BEGIN;

INSERT INTO hermandad (id, slug, nombre) VALUES
    ('11111111-1111-1111-1111-111111111111', 'hermandad-a', 'Hermandad Ficticia A'),
    ('22222222-2222-2222-2222-222222222222', 'hermandad-b', 'Hermandad Ficticia B');

-- 1) Trabajamos como la Hermandad A
SELECT set_config('app.hermandad_id', '11111111-1111-1111-1111-111111111111', true);

INSERT INTO hermano (hermandad_id, numero_registro, nombre, apellido1, apellido2, fecha_alta, fecha_antiguedad) VALUES
    (current_hermandad(), 1, 'José',  'García', 'Pérez',  '1980-03-01', '1980-03-01'),
    (current_hermandad(), 2, 'Ana',   'López',  'Ruiz',   '1980-03-01', '1980-03-01'),
    (current_hermandad(), 3, 'Luis',  'Martín', 'Sanz',   '1995-05-01', '1995-05-01'),
    (current_hermandad(), 4, 'Rocío', 'Díaz',   NULL,     '2010-01-01', '2010-01-01');

\echo '--- Números antes de la baja'
SELECT numero_registro, nombre, apellido1, numero_hermano FROM v_hermano ORDER BY numero_hermano;

UPDATE hermano SET estado = 'BAJA', fecha_baja = '2026-01-01', motivo_baja = 'VOLUNTARIA'
WHERE numero_registro = 2;

\echo '--- Números después de dar de baja a Ana (se recalculan solos)'
SELECT numero_registro, nombre, estado, numero_hermano FROM v_hermano ORDER BY numero_registro;

\echo '--- Búsqueda sin tildes: "garcia"'
SELECT nombre, apellido1 FROM hermano WHERE nombre_busqueda LIKE '%garcia%';

-- 2) Cambiamos a la Hermandad B: no debe ver nada de la A
SELECT set_config('app.hermandad_id', '22222222-2222-2222-2222-222222222222', true);

\echo '--- Hermanos visibles desde la Hermandad B (debe ser 0)'
SELECT count(*) AS visibles FROM hermano;

ROLLBACK;
