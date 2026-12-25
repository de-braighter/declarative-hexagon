package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.start.InventedPersons;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * How a request of an agent reaches the application: into the endpoint in this process, or over HTTP to the Node.js
 * build. Either way the test sends the same headers and bytes, and reads the same answer.
 */
interface McpWire {
  /** @param body the bytes, as an agent sends them; an answer without a body has none */
  Answer send(String method, String path, Map<String, String> headers, byte[] body) throws IOException;

  /** The header Authorization with which an agent acts for this invented person. */
  String bearer(String person);

  /** Where an invented person begins to sign in, such as /sign-in?key=…, or null without invented persons. */
  String start();

  /** @param headers by their name, in any case; body null where there is none */
  record Answer(int status, Map<String, String> headers, byte[] body) {}

  /** The endpoint in this process. */
  static McpWire of(RestEndpoint endpoint, InventedPersons persons) {
    return new McpWire() {
      @Override
      public Answer send(String method, String path, Map<String, String> headers, byte[] body) throws IOException {
        int mark = path.indexOf('?');
        String query = mark < 0 ? null : path.substring(mark + 1);
        RestEndpoint.Answer answer = endpoint.handle(new RestEndpoint.Request(method, mark < 0 ? path : path.substring(0, mark), query, headers, body));
        Map<String, String> named = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        named.putAll(answer.headers());
        if (answer.contentType() != null) named.put("Content-Type", answer.contentType());
        return new Answer(answer.status(), named, answer.body());
      }

      @Override
      public String bearer(String person) {
        return persons.bearer(person);
      }

      @Override
      public String start() {
        return persons.start();
      }
    };
  }

  /**
   * An application in another process, by its address and the start that it printed. The request is written byte by
   * byte, so that a header that Java's client would refuse, such as Host, goes as the test wrote it.
   */
  static McpWire over(URI address, String start) {
    return new McpWire() {
      @Override
      public Answer send(String method, String path, Map<String, String> headers, byte[] body) throws IOException {
        return Http.answerOf(address, Http.requestOf(method, path, headers, body));
      }

      @Override
      public String bearer(String person) {
        return "Bearer " + start.replaceFirst(".*key=", "") + "." + person;
      }

      @Override
      public String start() {
        return start;
      }
    };
  }

  /** A request and its answer as bytes of HTTP/1.1 on a connection of their own. */
  final class Http {
    private static final String LINE = "\r\n";
    private static final int MILLISECONDS_TO_ANSWER = 10_000;

    private Http() {}

    static byte[] requestOf(String method, String path, Map<String, String> headers, byte[] body) {
      StringBuilder head = new StringBuilder(method + " " + path + " HTTP/1.1" + LINE);
      headers.forEach((name, value) -> head.append(name).append(": ").append(value).append(LINE));
      head.append("Content-Length: ").append(body.length).append(LINE).append("Connection: close").append(LINE).append(LINE);
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      bytes.writeBytes(head.toString().getBytes(StandardCharsets.UTF_8));
      bytes.writeBytes(body);
      return bytes.toByteArray();
    }

    /** The answer, also where the server answered before it read the whole request and then closed. */
    static Answer answerOf(URI address, byte[] request) throws IOException {
      try (Socket socket = new Socket(address.getHost(), address.getPort())) {
        socket.setSoTimeout(MILLISECONDS_TO_ANSWER);
        try {
          socket.getOutputStream().write(request);
          socket.getOutputStream().flush();
        } catch (SocketException early) {
          // A server that refuses a body too large may close before it has read it; its answer is still there.
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
          socket.getInputStream().transferTo(bytes);
        } catch (SocketException reset) {
          // A server that resets the connection after its answer has still answered.
        }
        return parsed(bytes.toByteArray());
      }
    }

    private static Answer parsed(byte[] response) {
      String text = new String(response, StandardCharsets.ISO_8859_1);
      int end = text.indexOf(LINE + LINE);
      String[] lines = (end < 0 ? text : text.substring(0, end)).split(LINE);
      Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
      for (int line = 1; line < lines.length; line++) {
        int colon = lines[line].indexOf(':');
        headers.put(lines[line].substring(0, colon).trim(), lines[line].substring(colon + 1).trim());
      }
      byte[] body = end < 0 ? new byte[0] : java.util.Arrays.copyOfRange(response, end + 2 * LINE.length(), response.length);
      if (headers.getOrDefault("Transfer-Encoding", "").contains("chunked")) body = unchunked(body);
      return new Answer(Integer.parseInt(lines[0].split(" ")[1]), headers, body.length == 0 ? null : body);
    }

    private static byte[] unchunked(byte[] body) {
      String text = new String(body, StandardCharsets.ISO_8859_1);
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      int position = 0;
      while (position < text.length()) {
        int lineEnd = text.indexOf(LINE, position);
        int size = Integer.parseInt(text.substring(position, lineEnd).split(";")[0].trim(), 16);
        if (size == 0) break;
        bytes.write(body, lineEnd + LINE.length(), size);
        position = lineEnd + LINE.length() + size + LINE.length();
      }
      return bytes.toByteArray();
    }
  }
}
