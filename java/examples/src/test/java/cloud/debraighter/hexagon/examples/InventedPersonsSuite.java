package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The expenses with the invented persons of a start, judged over HTTP: a person is chosen by the key that the start
 * has printed, and nobody else gets in. A build that knows its persons another way runs only {@link ExpensesSuite}.
 */
abstract class InventedPersonsSuite extends ExpensesSuite {
  /** Where invented persons begin: the sign-in with the key that the start has printed. */
  private String key;
  /** The cookie with the key and without a person. */
  private String cookie;

  /** Where invented persons begin, with the key that the start has printed, such as /sign-in?key=… */
  abstract String startAddress();

  /** Runs after the suite of the expenses has started the build. */
  @BeforeAll
  void learnTheKey() throws Exception {
    String start = startAddress();
    key = start.split("key=")[1];
    var first = http.page("GET", start);
    assertEquals(303, first.status());
    assertEquals("/sign-in?back=%2Fui%2F", first.headers().firstValue("Location").orElseThrow());
    cookie = first.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
  }

  private String cookie(String person) {
    return cookie + "." + person;
  }

  /** The headers of a request by this person, with another cookie beside. */
  @Override
  String[] as(String person) {
    return new String[] {"Cookie", "other=1; " + cookie(person), "Sec-Fetch-Site", "same-origin"};
  }

  @Test
  void aPersonIsChosenAndLeavesAgain() throws Exception {
    String page = http.page("GET", "/sign-in", "Cookie", cookie).text();
    assertTrue(page.contains("These persons are invented") && page.contains("<button>Kim</button>"), page);
    var in = http.page("POST", "/sign-in?key=" + key + "&person=Sam&back=/ui/", "Sec-Fetch-Site", "same-origin");
    assertEquals(303, in.status());
    assertEquals("/ui/", in.headers().firstValue("Location").orElseThrow());
    String chosen = in.headers().firstValue("Set-Cookie").orElseThrow();
    assertTrue(chosen.contains("HttpOnly") && chosen.contains("SameSite=Lax"), chosen);
    assertEquals(200, http.page("GET", "/expenses", "Cookie", chosen.split(";")[0]).status());
    var out = http.page("POST", "/sign-out", "Sec-Fetch-Site", "same-origin", "Cookie", cookie("Sam"));
    assertEquals(204, out.status());
    String nobody = out.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    assertEquals(401, http.page("GET", "/expenses", "Cookie", nobody).status());
    // The key is still there, so the next person can be chosen.
    assertEquals(200, http.page("GET", "/sign-in", "Cookie", nobody).status());
    assertEquals(405, http.page("GET", "/sign-out").status());
    assertEquals(400, http.page("POST", "/sign-in?key=" + key + "&person=Eve", "Sec-Fetch-Site", "same-origin").status());
    assertEquals(401, http.page("GET", "/expenses", "Cookie", cookie("Eve")).status());
  }

  /** The key and the name take the place of the token that a provider would give to a program. */
  @Test
  void aProgramActsForAPersonWithTheKey() throws Exception {
    assertEquals(200, http.page("GET", "/expenses", "Authorization", "Bearer " + key + ".Sam").status());
    var refused = http.page("GET", "/expenses", "Authorization", "Bearer guess.Sam", "Cookie", cookie("Sam"));
    assertEquals(401, refused.status());
    assertEquals("Bearer", refused.headers().firstValue("WWW-Authenticate").orElseThrow());
    assertEquals(403, http.page("GET", "/expenses", "Authorization", "Bearer " + key + ".Sam", "Via", "x").status());
  }

  /** A proxy need not show itself, so the header alone would not be enough. */
  @Test
  void withoutTheKeyNobodyIsInvented() throws Exception {
    assertEquals(403, http.page("GET", "/sign-in").status());
    assertEquals(403, http.page("GET", "/sign-in?key=guess").status());
    assertEquals(403, http.page("POST", "/sign-in?person=Sam", "Sec-Fetch-Site", "same-origin").status());
    String name = cookie.split("=")[0];
    for (String sent : new String[] {name + "=Sam", name + "=.Sam", name + "=guess.Sam", name + "=" + key}) {
      assertEquals(401, http.page("GET", "/expenses", "Cookie", sent).status(), sent);
    }
  }

  /** A backslash cannot stand in an address, so it is sent as the browser sends it. */
  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example/", "//evil.example/", "/%5Cevil.example", "javascript:alert(1)", "/a%0D%0Ab",
      "/%C4%8D%C4%8ASet-Cookie:x=y", "/%C4%AFevil.example", ""})
  void theWayBackStaysInTheApplication(String back) throws Exception {
    var answer = http.page("POST", "/sign-in?key=" + key + "&person=Sam&back=" + back, "Sec-Fetch-Site", "same-origin");
    assertEquals("/ui/", answer.headers().firstValue("Location").orElseThrow());
  }

  @ParameterizedTest
  @ValueSource(strings = {"Forwarded", "X-Forwarded-For", "X-Forwarded-Host", "Via", "X-Real-IP"})
  void behindAProxyNobodyIsInvented(String header) throws Exception {
    assertEquals(403, http.page("GET", "/expenses", header, "x", "Cookie", cookie("Sam")).status());
    assertEquals(403, http.page("GET", "/sign-in", header, "x").status());
  }

  /** A cookie is sent by the browser whoever has made the page, so a change with it has to show where it comes from. */
  @ParameterizedTest
  @CsvSource({"Sec-Fetch-Site, same-origin, 204", "Origin, this, 204", "X-Other, x, 403",
      "Origin, http://evil.example, 403", "Sec-Fetch-Site, cross-site, 403", "Sec-Fetch-Site, same-site, 403"})
  void aChangeWithACookieShowsWhereItComesFrom(String header, String value, int status) throws Exception {
    String path = expense(false);
    String origin = value.equals("this") ? address.getScheme() + "://" + address.getRawAuthority() : value;
    assertEquals(status, http.page("DELETE", path, "Cookie", cookie("Sam"), header, origin).status());
  }
}
