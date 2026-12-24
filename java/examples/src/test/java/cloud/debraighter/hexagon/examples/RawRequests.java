package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Requests that Java's HTTP client refuses to send, such as one with two Host headers or a target in absolute form,
 * written byte by byte to a socket. {host} in the text stands for the host and port of the application. The
 * answer is read until the server closes the connection, so the text should ask for "Connection: close".
 */
final class RawRequests {
  private static final List<String> RECORDED = List.of("Content-Type", "Allow", "X-Total-Count", "Cache-Control", "WWW-Authenticate");
  private static final String LINE = "\r\n";
  private static final int SECONDS_TO_ANSWER = 10;
  private static final int MILLISECONDS = 1000;

  private RawRequests() {}

  static ObjectNode answerOf(URI base, String raw, ObjectMapper json) throws IOException {
    String text = raw.replace("{host}", base.getHost() + ":" + base.getPort());
    try (Socket socket = new Socket(base.getHost(), base.getPort())) {
      socket.setSoTimeout(SECONDS_TO_ANSWER * MILLISECONDS);
      socket.getOutputStream().write(text.getBytes(StandardCharsets.ISO_8859_1));
      socket.getOutputStream().flush();
      return answerOf(readAll(socket.getInputStream()), json);
    }
  }

  private static String readAll(InputStream input) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try {
      input.transferTo(bytes);
    } catch (java.net.SocketException closed) {
      // a server that resets the connection after its answer has still answered
    }
    return bytes.toString(StandardCharsets.UTF_8);
  }

  private static ObjectNode answerOf(String response, ObjectMapper json) {
    ObjectNode answer = json.createObjectNode();
    int end = response.indexOf(LINE + LINE);
    String head = end < 0 ? response : response.substring(0, end);
    String body = end < 0 ? "" : response.substring(end + 2 * LINE.length());
    List<String> lines = head.lines().toList();
    answer.put("status", lines.isEmpty() ? 0 : Integer.parseInt(lines.getFirst().split(" ")[1]));
    ObjectNode headers = answer.putObject("headers");
    boolean chunked = false;
    for (String line : lines.subList(Math.min(1, lines.size()), lines.size())) {
      int colon = line.indexOf(':');
      String name = line.substring(0, colon).trim();
      String value = line.substring(colon + 1).trim();
      if (name.equalsIgnoreCase("Transfer-Encoding") && value.toLowerCase(Locale.ROOT).contains("chunked")) chunked = true;
      RECORDED.stream().filter(name::equalsIgnoreCase).findFirst().ifPresent(recorded -> headers.put(recorded, value));
    }
    String text = chunked ? unchunked(body) : body;
    if (!text.isEmpty()) answer.put("body", text);
    return answer;
  }

  private static String unchunked(String body) {
    StringBuilder text = new StringBuilder();
    int position = 0;
    while (position < body.length()) {
      int lineEnd = body.indexOf(LINE, position);
      int size = Integer.parseInt(body.substring(position, lineEnd).split(";")[0].trim(), 16);
      if (size == 0) break;
      text.append(body, lineEnd + LINE.length(), lineEnd + LINE.length() + size);
      position = lineEnd + LINE.length() + size + LINE.length();
    }
    return text.toString();
  }
}
