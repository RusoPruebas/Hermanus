-- Se ejecuta solo la PRIMERA vez que arranca el contenedor (volumen vacío).
-- Dos roles separados: así la aplicación nunca es propietaria de las tablas
-- y Row-Level Security siempre se le aplica.

-- Propietario del esquema: lo usan las migraciones (Flyway).
CREATE ROLE app_migraciones LOGIN PASSWORD 'migraciones_dev';

-- Rol con el que se conecta la aplicación: sin BYPASSRLS, sin propiedad de tablas.
CREATE ROLE app_runtime LOGIN PASSWORD 'runtime_dev' NOBYPASSRLS;

CREATE DATABASE hermanus OWNER app_migraciones;
