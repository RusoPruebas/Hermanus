# Hermanus · Protección de datos (RGPD)

> Documento técnico-orientativo del proyecto. **No es asesoramiento jurídico.**
> Antes de ofrecer Hermanus a hermandades con datos reales, revisarlo con un
> profesional de protección de datos (y con la delegación diocesana correspondiente).

## 1. Quién es quién

| Papel | Quién | Qué implica |
|---|---|---|
| **Responsable del tratamiento** | Cada hermandad | Decide para qué y cómo se usan los datos de sus hermanos. Responde ante ellos y ante la autoridad de control. |
| **Encargado del tratamiento** | Quien presta Hermanus como servicio (tú) | Trata los datos **solo por cuenta y según instrucciones** de la hermandad (art. 28 RGPD). |
| **Subencargados** | Proveedor de hosting, base de datos, almacenamiento de ficheros, email transaccional | Necesitan autorización previa del responsable y un contrato con las mismas obligaciones. |

## 2. Marco aplicable a una hermandad

- **Categoría especial (art. 9.1 RGPD):** pertenecer a una hermandad revela creencias religiosas.
- **Excepción que permite tratarlos (art. 9.2.d RGPD):** tratamiento por una entidad sin ánimo de lucro de fines religiosos, referido a sus miembros, sin comunicarlos fuera sin consentimiento.
- **Normativa canónica (art. 91 RGPD):** la Conferencia Episcopal Española aprobó en 2018 un Decreto General sobre protección de datos de la Iglesia Católica en España. Es complementario: **no desplaza al RGPD**. Cada hermandad debe consultar con su diócesis cómo le aplica.
- **LOPDGDD (Ley Orgánica 3/2018):**
  - Menores: por debajo de 14 años actúan sus representantes legales (art. 7).
  - Fallecidos: el RGPD no les aplica, pero sus herederos pueden ejercer ciertos derechos (art. 3).
  - Bloqueo de datos antes de suprimirlos (art. 32).

## 3. Obligaciones como encargado del tratamiento

1. **Contrato de encargo por escrito con cada hermandad (art. 28.3).** Debe recoger:
   - objeto, duración, naturaleza y finalidad del tratamiento;
   - tipos de datos y categorías de interesados;
   - tratar los datos solo según sus instrucciones documentadas;
   - confidencialidad de las personas con acceso;
   - medidas de seguridad (art. 32);
   - régimen de subencargados: lista y aviso previo de cambios;
   - ayuda a la hermandad con los derechos de los hermanos, las brechas y la evaluación de impacto;
   - **al terminar el servicio: devolver los datos y borrarlos**;
   - permitir auditorías.
2. **Registro de actividades de tratamiento como encargado (art. 30.2).** La exención para entidades de menos de 250 trabajadores **no aplica** cuando hay categorías especiales (art. 30.5).
3. **Brechas de seguridad.** Avisar a la hermandad **sin dilación indebida** (art. 33.2), para que ella pueda notificar a la autoridad en 72 h. Hace falta un procedimiento escrito.
4. **Subencargados en la UE.** Contratos de encargo (DPA) firmados con cada proveedor y región de servidores en la UE.
   - Si el proveedor es una empresa estadounidense, aunque los servidores estén en la UE, documentar el marco de transferencias (EU-US Data Privacy Framework o cláusulas contractuales tipo).
   - Para datos de esta categoría, valorar proveedores europeos. Se decide en la Fase 4.
5. **Delegado de Protección de Datos (art. 37).** Es obligatorio si la actividad principal consiste en tratar categorías especiales **a gran escala**. Con pocas hermandades es discutible; hay que reevaluarlo según crezca.
6. **No usar los datos para nada propio.** Ni estadísticas, ni marketing, ni entrenar nada. Si se hiciera, se pasaría a ser responsable, con todas sus obligaciones.

## 4. Obligaciones de cada hermandad que Hermanus ayuda a cumplir

| Obligación de la hermandad | Cómo ayuda la app |
|---|---|
| **Evaluación de impacto (EIPD)**: la lista de la AEPD la exige, en la mayoría de los casos, con dos o más criterios. Aquí se cumplen al menos dos: categorías especiales (criterio 4) y menores de 14 años (criterio 9). | Documentación de las medidas técnicas de este fichero para adjuntarla a su EIPD. |
| Informar a los hermanos (arts. 13-14) | Texto informativo configurable en la ficha de alta (futuro). |
| Derecho de acceso y portabilidad | Exportación de la ficha completa de un hermano (CSV/PDF). |
| Rectificación | Edición con auditoría. |
| Supresión / limitación | Baja → bloqueo → borrado o anonimización según la política de conservación de la hermandad. |
| Seguridad (art. 32) | Ver sección 5. |
| Responsabilidad proactiva (art. 5.2) | Registro de auditoría: quién consulta o modifica qué. |

**Decisión pendiente de cada hermandad:** cuánto tiempo conserva los datos de un hermano tras la baja. El libro histórico de hermanos tiene valor de archivo, pero los datos de contacto no. Hermanus permitirá anonimizar los datos de contacto y conservar nombre, fechas y referencia del libro.

## 5. Privacidad desde el diseño (art. 25): qué hace Hermanus

| Medida | Implementación |
|---|---|
| Aislamiento entre hermandades | Columna `hermandad_id` + Row-Level Security de PostgreSQL + claves foráneas compuestas |
| Mínimo privilegio | Roles por hermandad (Hermano Mayor, Secretario, Tesorero, Junta). La app usa un rol de BD sin `BYPASSRLS` y que no es propietario de las tablas. |
| El proveedor no ve los datos | El administrador de plataforma gestiona hermandades, pero RLS no le da acceso a sus datos |
| Cifrado | TLS en tránsito · disco cifrado del proveedor · AES-256-GCM en la aplicación para DNI, contacto y dirección · HMAC por hermandad para buscar por DNI |
| Trazabilidad | `registro_auditoria` de solo inserción, sin valores sensibles en claro |
| Minimización | No se importan sexo ni profesión. Las filas de importación caducan a los 7 días. El fichero subido se borra tras analizarlo. |
| Integridad documental | Actas firmadas inmutables y hash SHA-256 del PDF firmado |
| Desarrollo | Solo datos ficticios. `.gitignore` bloquea `.mdb`, `.accdb`, `.xlsx` y `.csv`. |