# Integraciones externas (Brevo · PayPal · Gotenberg)

Todo es configurable por propiedades, y cada clave acepta una variable de
entorno con el mismo nombre en mayúsculas (por ejemplo
`NUBI_BREVO_API_KEY`). Los valores locales con credenciales se dejan en
`config/application.properties`, que está en `.gitignore`.

## Brevo — invitaciones y reportes por correo

| Propiedad | Entorno | Descripción |
| --- | --- | --- |
| `nubi.brevo.api-key` | `NUBI_BREVO_API_KEY` | API key de Brevo (SMTP & Email) |
| `nubi.brevo.base-url` | `NUBI_BREVO_BASE_URL` | `https://api.brevo.com/v3` |
| `nubi.brevo.sender-email` | `NUBI_BREVO_SENDER_EMAIL` | Remitente **verificado** en Brevo |
| `nubi.brevo.sender-name` | `NUBI_BREVO_SENDER_NAME` | Nombre que aparece en el buzón |

Si falta la API key, el envío es *best effort*: la invitación o el reporte
queda guardado y solo se registra un aviso en el log.

Se dispara desde `POST /api/v1/profiles/{profileId}/caregivers`
(`CaregiverInvitationNotifier`) con el enlace de registro de la cuenta
afiliada: `{frontend}/registro?perfil=…&rol=…&correo=…`.

## PayPal — cambio de plan

| Propiedad | Entorno | Descripción |
| --- | --- | --- |
| `nubi.paypal.client-id` | `NUBI_PAYPAL_CLIENT_ID` | Client ID de la app PayPal |
| `nubi.paypal.client-secret` | `NUBI_PAYPAL_CLIENT_SECRET` | Secret (solo servidor) |
| `nubi.paypal.environment` | `NUBI_PAYPAL_ENVIRONMENT` | `sandbox` o `live` |
| `nubi.paypal.base-url` | `NUBI_PAYPAL_BASE_URL` | `https://api-m.sandbox.paypal.com` / `…/api-m.paypal.com` |
| `nubi.paypal.return-url` | `NUBI_PAYPAL_RETURN_URL` | A dónde vuelve PayPal (`…/pago`) |
| `nubi.paypal.currency` | `NUBI_PAYPAL_CURRENCY` | Moneda de cobro (`USD` por defecto) |

> PayPal responde `CURRENCY_NOT_SUPPORTED` para PEN, así que el catálogo se
> publica en soles y se cobra en `USD` con precios equivalentes (S/ 9.99 ≈
> 2.65 USD, S/ 29.90 ≈ 7.95 USD). Si habilitas PEN para tu cuenta, cambia
> `NUBI_PAYPAL_CURRENCY=PEN`.

Flujo:

1. `POST /api/v1/subscriptions/checkout` → `{ plan }` → devuelve `orderId` + `approveUrl`.
2. El navegador redirige a `approveUrl` (PayPal).
3. PayPal vuelve a `/pago?resultado=ok`; el frontend llama a
   `POST /api/v1/subscriptions/checkout/capture` con el `orderId` guardado.
4. El backend captura la orden y aplica el plan a la suscripción.

El plan viaja en el `custom_id` de la orden, así que no hay estado en
memoria. `INSTITUTIONAL` no se compra en línea (es "a medida").

## Gotenberg + Thymeleaf + Chart.js — reportes en PDF

| Propiedad | Entorno | Descripción |
| --- | --- | --- |
| `nubi.gotenberg.url` | `NUBI_GOTENBERG_URL` | URL del servidor Gotenberg (vacío = desactivado) |
| `nubi.report.currency` | `NUBI_REPORT_CURRENCY` | `PEN` por defecto |
| `nubi.report.window-days` | `NUBI_REPORT_WINDOW_DAYS` | Ventana por defecto (30) |

Levantar Gotenberg en local:

```bash
docker run --rm -p 3000:3000 gotenberg/gotenberg:8
```

`templates/report.html` se pinta con Thymeleaf y Chart.js va
**embebido** (`static/vendor/chart.umd.js`), de modo que Gotenberg no necesita
salir a Internet para dibujar los gráficos.

Endpoints:

- `GET  /api/v1/profiles/{profileId}/reports?days=30` → datos agregados (JSON)
- `GET  /api/v1/profiles/{profileId}/reports/pdf?days=30` → PDF
- `POST /api/v1/profiles/{profileId}/reports/share` → `{ email, name, days }`
- `GET  /api/v1/profiles/{profileId}/reports/status` → `{ ready }`

El acceso al perfil lo valida el `ProfileAccessInterceptor` común.

## Render

En el dashboard, define como secretos: `NUBI_BREVO_API_KEY`,
`NUBI_BREVO_SENDER_EMAIL`, `NUBI_PAYPAL_CLIENT_ID`, `NUBI_PAYPAL_CLIENT_SECRET`,
`NUBI_PAYPAL_ENVIRONMENT`, `NUBI_FRONTEND_BASE_URL`, `NUBI_PAYPAL_RETURN_URL`
y `NUBI_GOTENBERG_URL` (puede ser un Gotenberg propio en el mismo plan).
