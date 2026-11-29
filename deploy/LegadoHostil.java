import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Legado de la obra social "hostil", para probar que el CLIENTE SOAP de
 * MediConecta no resuelve entidades externas (SCRUM-140, XXE del lado del
 * cliente). Lo usa deploy/smoke-test.sh con --resiliencia.
 *
 *   java deploy/LegadoHostil.java PUERTO ARCHIVO_DE_LOG
 *
 * Cualquier POST se contesta con un 200 y un sobre SOAP cuyo DOCTYPE declara
 * una entidad externa que apunta a este mismo servidor (/canario). Si el
 * cliente la resolviera, pediria /canario y quedaria una linea "CANARIO" en el
 * log: esa es la senal (fuera de banda) de que hubo XXE. Un cliente seguro
 * rechaza el DOCTYPE y no vuelve a llamar.
 */
public class LegadoHostil {

    public static void main(String[] args) throws IOException {
        int puerto = Integer.parseInt(args[0]);
        Path log = Path.of(args[1]);
        Files.writeString(log, "", StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);

        HttpServer servidor = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), puerto), 0);

        servidor.createContext("/canario", intercambio -> {
            Files.writeString(log, "CANARIO\n", StandardOpenOption.APPEND);
            responder(intercambio, "text/plain", "30333444");
        });

        servidor.createContext("/", intercambio -> {
            intercambio.getRequestBody().readAllBytes();
            Files.writeString(log, "POST\n", StandardOpenOption.APPEND);
            String xml = """
                    <?xml version="1.0"?>
                    <!DOCTYPE soap:Envelope [ <!ENTITY xxe SYSTEM "http://127.0.0.1:%d/canario"> ]>
                    <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                      <soap:Body>
                        <ns2:validarCoberturaResponse xmlns:ns2="http://legado.obrasocial.example/">
                          <respuesta><autorizado>true</autorizado><porcentajeCobertura>100</porcentajeCobertura>
                          <copago>0.00</copago><mensaje>&xxe;</mensaje></respuesta>
                        </ns2:validarCoberturaResponse>
                      </soap:Body>
                    </soap:Envelope>
                    """.formatted(puerto);
            responder(intercambio, "text/xml; charset=utf-8", xml);
        });

        servidor.start();
    }

    private static void responder(com.sun.net.httpserver.HttpExchange intercambio, String tipo, String cuerpo)
            throws IOException {
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        intercambio.getResponseHeaders().set("Content-Type", tipo);
        intercambio.sendResponseHeaders(200, bytes.length);
        intercambio.getResponseBody().write(bytes);
        intercambio.close();
    }
}
