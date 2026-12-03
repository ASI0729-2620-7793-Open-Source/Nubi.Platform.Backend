package com.acme.nubi.platform.shared.application.ports;

/**
 * Puerto de salida para el correo transaccional (Brevo).
 *
 * <p>Los casos de uso solo ven esta interfaz: el proveedor, la API key y el
 * remitente viven detrás de la capa de infraestructura (anti-corruption layer).
 * Ningún método lanza excepciones: un fallo de correo nunca debe revertir una
 * operación de negocio, así que se informa con el booleano de resultado.
 */
public interface OutboundEmailService {

    /** true si hay credenciales configuradas y se puede enviar. */
    boolean isConfigured();

    /** Envía un correo HTML. false si el proveedor lo rechaza o no está configurado. */
    boolean send(String toEmail, String toName, String subject, String htmlContent);

    /** Igual que {@link #send} con un adjunto (por ejemplo un reporte en PDF). */
    boolean sendWithAttachment(String toEmail,
                               String toName,
                               String subject,
                               String htmlContent,
                               byte[] attachment,
                               String fileName,
                               String mediaType);
}
