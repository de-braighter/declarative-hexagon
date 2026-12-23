package cloud.debraighter.hexagon.lending;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.nio.file.Path;

/**
 * The library and the desk as one application. The weave file says what it is made of, and this class only
 * says which part brings code of its own.
 */
public final class Lending {
  private Lending() {}

  public static void main(String[] args) throws IOException {
    Server server = start(8080, Path.of("../example/lending/weave.yaml"), "lending", new InMemoryBroker());
    System.out.println("Listening on " + server.uri());
  }

  public static Server start(int port, Path weaveFile, String database, Broker broker) throws IOException {
    var registries = Start.registries(database, broker);
    return new Server(port, Weaver.application(weaveFile,
        part -> part.equals("library") ? Library.code(registries.apply(part)) : registries.apply(part)));
  }
}
