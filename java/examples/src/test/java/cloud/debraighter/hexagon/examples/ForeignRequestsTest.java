package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.shop.Shop;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Pages beside the resources, and what a browser may send from elsewhere. */
class ForeignRequestsTest {
  private static final Path WEAVE = Path.of("../../example/shop/weave.yaml");
  private static final byte[] PAGE = "<p>Hello</p>".getBytes(StandardCharsets.UTF_8);

  private static Weaver.Application application(String path) throws Exception {
    return Weaver.application(WEAVE, Shop.registry("foreign").pages(
        (resources, problems) -> Map.of(path, new Pages.File("text/html; charset=utf-8", PAGE))));
  }

  private static RestEndpoint.Request request(String method, String path, String body, String... headers) {
    Map<String, String> named = new HashMap<>(Map.of("host", "shop.example:8080", "content-type", "application/json"));
    for (int i = 0; i < headers.length; i += 2) named.put(headers[i], headers[i + 1]);
    return new RestEndpoint.Request(method, path, null, named, body.getBytes(StandardCharsets.UTF_8));
  }

  @ParameterizedTest
  @CsvSource(nullValues = "none", value = {
      "none,                      none,        201",
      "http://shop.example:8080,  none,        201",
      "https://shop.example:8080, same-origin, 201",
      "https://behind.a.proxy,    same-origin, 201",
      "http://evil.example,       none,        403",
      "http://shop.example:9090,  none,        403",
      "null,                      none,        403",
      "http://evil.example,       cross-site,  403",
      "http://shop.example:8080,  same-site,   403"})
  void onlyTheOwnPageMayChangeSomething(String origin, String site, int status) throws Exception {
    var endpoint = new RestEndpoint(application("/ui/"));
    Map<String, String> headers = new HashMap<>(Map.of("host", "shop.example:8080", "content-type", "application/json"));
    if (origin != null) headers.put("origin", origin);
    if (site != null) headers.put("sec-fetch-site", site);
    byte[] body = "{\"name\":\"Ada\"}".getBytes(StandardCharsets.UTF_8);
    assertEquals(status, endpoint.handle(new RestEndpoint.Request("POST", "/customers", null, headers, body)).status());
    assertEquals(200, endpoint.handle(new RestEndpoint.Request("GET", "/customers", null, headers, new byte[0])).status());
  }

  /** What a form of any web site can send without asking first. */
  @ParameterizedTest
  @CsvSource({"text/plain, 415", "application/x-www-form-urlencoded, 415", "application/json; charset=utf-8, 201"})
  void aBodyIsJson(String type, int status) throws Exception {
    var endpoint = new RestEndpoint(application("/ui/"));
    assertEquals(status, endpoint.handle(request("POST", "/customers", "{\"name\":\"Ada\"}", "content-type", type)).status());
  }

  @Test
  void aPageIsServedBesideTheResources() throws Exception {
    var endpoint = new RestEndpoint(application("/ui/"));
    var page = endpoint.handle(request("GET", "/ui/", ""));
    assertEquals(200, page.status());
    assertArrayEquals(PAGE, page.body());
    assertEquals("nosniff", page.headers().get("X-Content-Type-Options"));
    String policy = page.headers().get("Content-Security-Policy");
    assertTrue(policy.contains("frame-ancestors 'none'") && policy.contains("default-src 'none'"), policy);
    assertEquals("ui/", endpoint.handle(request("GET", "/ui", "")).headers().get("Location"));
    assertEquals(405, endpoint.handle(request("DELETE", "/ui/", "")).status());
    assertEquals(404, endpoint.handle(request("GET", "/ui/other", "")).status());
  }

  @Test
  void aPageMayNotHideAResource() {
    var error = assertThrows(IllegalArgumentException.class, () -> application("/customers/"));
    assertTrue(error.getMessage().contains("/customers: the application serves its pages under this path"), error::getMessage);
  }

  /** Java's own client does not let a test choose the host. */
  @ParameterizedTest
  @CsvSource({"localhost, 200", "127.0.0.1:1, 200", "[::1]:1, 200", "evil.example, 421", "localhost.evil.example, 421"})
  void theServerAnswersOnlyToTheNamesOfThisMachine(String host, int status) throws Exception {
    try (Server server = new Server(0, application("/ui/"));
        Socket socket = new Socket("localhost", server.uri().getPort())) {
      socket.getOutputStream().write(("GET /ui/ HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n")
          .getBytes(StandardCharsets.US_ASCII));
      String answer = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      assertTrue(answer.startsWith("HTTP/1.1 " + status), answer);
    }
  }
}
