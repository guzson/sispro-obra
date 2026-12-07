# Guía para publicar SISPRO-OBRA en Render (con envío de correo de recuperación)

Con estos pasos, **cualquier usuario registrado que pida recuperar su contraseña recibe el enlace en su correo** (Gmail, Outlook, Hotmail, etc.)
y el enlace abre desde cualquier dispositivo, porque usa la dirección pública `https://...onrender.com`.

> Por qué Brevo: el plan gratuito de Render **bloquea el correo por SMTP** (puertos 25, 465 y 587), así que Gmail por SMTP no funciona allí.
> Brevo se usa por su **API web (HTTPS)**, que sí funciona. Su plan gratuito permite 300 correos por día.

## Parte 1 · Brevo (una sola vez)
1. Crea una cuenta gratuita en **brevo.com**.
2. Entra a **Senders, domains & dedicated IPs → Senders → Add a sender** y registra el correo que enviará los mensajes
   (puede ser un Gmail). Brevo te manda un mensaje de confirmación: abre el enlace para **verificarlo**.
3. Entra a **SMTP & API → API keys → Generate a new API key**. Copia la clave (empieza con `xkeysib-`). No se vuelve a mostrar.
   - **No la escribas en el código ni la subas a GitHub.** Solo va como variable en Render.
4. Si Brevo te pide validar o activar tu cuenta para enviar correos transaccionales, complétalo antes de probar.

## Parte 2 · GitHub
1. Sube el proyecto a un repositorio de GitHub (de preferencia **privado**).
2. Comprueba que `application.properties` tenga vacías las líneas `spring.mail.username` y `spring.mail.password`.

## Parte 3 · Render
1. En **render.com** → **New → Blueprint** → elige tu repositorio. Render lee el archivo `render.yaml` y crea la base de datos y la aplicación.
2. Cuando pida valores, completa:
   | Variable | Qué poner |
   | --- | --- |
   | `ADMIN_CORREO` | Correo del primer administrador |
   | `ADMIN_CLAVE` | Su contraseña (mínimo 8 caracteres, con mayúscula, minúscula y número) |
   | `BREVO_API_KEY` | La clave `xkeysib-...` de Brevo |
   | `MAIL_FROM` | El correo remitente que verificaste en Brevo |
3. Pulsa **Apply** y espera a que termine el despliegue (la primera vez tarda varios minutos).
4. Abre la dirección `https://sispro-obra.onrender.com` (o la que te muestre Render) e inicia sesión con `ADMIN_CORREO` y `ADMIN_CLAVE`.

El enlace de los correos se arma solo con la dirección pública de Render (`RENDER_EXTERNAL_URL`). Si luego usas un dominio propio, crea la variable
`BASE_URL` con ese dominio.

## Parte 4 · Probar la recuperación
1. Crea un usuario con tu correo real (desde **Usuarios** o en `/registro`).
2. Cierra sesión, pulsa **¿Olvidaste tu contraseña?** y escribe ese correo.
3. En unos segundos llega el correo con el logo y el botón **Crear nueva contraseña**. Revisa también **Spam**.
4. En el log de Render debe aparecer `ENVÍO POR API DE BREVO ACTIVO` al arrancar y `Correo de recuperación enviado (Brevo)` al pedir el enlace.

## Si el correo no llega (mira los **Logs** del servicio en Render)
| Mensaje en el log | Causa |
| --- | --- |
| `Brevo respondió 401` | La clave `BREVO_API_KEY` está mal o fue revocada |
| `Brevo respondió 400` con "sender" | `MAIL_FROM` no es un remitente verificado en Brevo |
| `correo NO configurado` al arrancar | Faltan `BREVO_API_KEY` o `MAIL_FROM` |
| Aparece "enviado" pero no llega | Revisa Spam; los remitentes @gmail.com pueden caer ahí. Lo ideal es un correo de dominio propio autenticado en Brevo |
| No aparece nada | El correo no está registrado en el sistema, la cuenta está desactivada o se pidió otro enlace hace menos de 1 minuto |

## Cosas que debes saber de Render gratuito
- **La aplicación se "duerme"** tras un rato sin visitas; el primer acceso tarda. Esto afecta también al primer clic del enlace del correo.
- **Las fotos de incidencias no son permanentes:** el disco se borra en cada despliegue. Para conservarlas hace falta un disco persistente (plan de pago)
  y definir `UPLOADS_DIR` con su ruta de montaje.
- **La base PostgreSQL gratuita de Render tiene vencimiento** (en el momento de escribir esta guía, a los 30 días de creada). Revisa las condiciones vigentes
  en la documentación de Render y exporta tus datos si la necesitas más tiempo.
- La hora del sistema se muestra en zona horaria de Lima (`TZ=America/Lima`).
