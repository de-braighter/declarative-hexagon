package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Storage;
import cloud.debraighter.hexagon.sql.OwnTables;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.sql.DataSource;

/**
 * The tables in a file of H2. H2 cannot take back the change of a table, so a change happens to a copy,
 * and the copy takes the place of the file in one step. Whatever ends the process, the file is either
 * as before or as after.
 */
final class FileStorage implements Storage {
  private static final String SUFFIX = ".mv.db";

  private final Path name;
  private final Function<Path, DataSource> open;
  private final Consumer<String> says;
  private final Runnable end;
  /** Held as long as the application runs, also in the moment when one file takes the place of the other. */
  private FileChannel lock;
  /** The changed copy, until it takes the place of the file. */
  private OwnTables changed;
  /** What the change has to say, once it has happened. */
  private final List<String> said = new ArrayList<>();

  /**
   * @param name the file without the ending that H2 gives it
   * @param open opens the file with such a name
   * @param end what has to happen before the file closes
   */
  FileStorage(Path name, Function<Path, DataSource> open, Consumer<String> says, Runnable end) {
    this.name = name;
    this.open = open;
    this.says = says;
    this.end = end;
  }

  @Override
  public List<String> check(Path migrations, List<Resource> resources) {
    return tables(name).check(migrations, resources);
  }

  @Override
  public List<String> prepare(Path migrations, List<Resource> resources) {
    try {
      Files.createDirectories(name.getParent());
      if (!lock()) return List.of("The file of the database belongs to another application that still runs. Stop it first");
      List<String> problems = follow(migrations, resources);
      if (!problems.isEmpty()) close();
      return problems;
    } catch (IOException e) {
      close();
      throw new UncheckedIOException("The file of the database could not be prepared: " + e.getMessage(), e);
    } catch (RuntimeException e) {
      close();
      throw e;
    }
  }

  /** The file of a part has the name of the part at its end, and no part can have a ~ in its name. */
  private Path next() {
    return name.resolveSibling(name.getFileName() + "~next");
  }

  private List<String> follow(Path migrations, List<Resource> resources) throws IOException {
    Path file = file(name);
    Files.deleteIfExists(file(next())); // a start before this one did not come to its end
    boolean there = Files.exists(file);
    if (there && tables(name).settled(migrations, resources)) return List.of();
    if (Files.isSymbolicLink(file)) {
      return List.of("The file of the database is a link, and a changed copy could not take its place. Name the file that it leads to");
    }
    if (there) Files.copy(file, file(next()));
    said.clear();
    changed = new OwnTables(open.apply(next()), said::add);
    return changed.prepare(migrations, resources);
  }

  @Override
  public void commit() {
    if (changed == null) return;
    try {
      changed.commit();
      changed = null;
      force(file(next()), StandardOpenOption.WRITE);
      Files.move(file(next()), file(name), StandardCopyOption.ATOMIC_MOVE);
      forceDirectory();
      said.forEach(says);
    } catch (IOException e) {
      throw new UncheckedIOException("The file of the database could not be replaced: " + e.getMessage(), e);
    }
  }

  private OwnTables tables(Path name) {
    return new OwnTables(open.apply(name), says);
  }

  private static Path file(Path name) {
    return name.resolveSibling(name.getFileName() + SUFFIX);
  }

  private boolean lock() throws IOException {
    lock = FileChannel.open(name.resolveSibling(name.getFileName() + ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
    try {
      if (lock.tryLock() != null) return true;
    } catch (OverlappingFileLockException e) {
      // It runs in this very process.
    }
    lock.close();
    lock = null;
    return false;
  }

  private void forceDirectory() {
    try {
      force(name.getParent(), StandardOpenOption.READ);
    } catch (IOException e) {
      // Windows does not open a directory. The new name is then on the disk a little later.
    }
  }

  private static void force(Path path, StandardOpenOption option) throws IOException {
    try (FileChannel channel = FileChannel.open(path, option)) {
      channel.force(true);
    }
  }

  @Override
  public void close() {
    if (lock == null) return;
    end.run();
    try (FileChannel ending = lock) {
      lock = null;
      if (changed != null) changed.close();
      changed = null;
      Files.deleteIfExists(file(next()));
      if (Files.exists(file(name))) {
        try (var connection = open.apply(name).getConnection(); var statement = connection.createStatement()) {
          statement.execute("shutdown");
        }
      }
    } catch (IOException | SQLException e) {
      says.accept("The file of the database is not closed: " + e.getMessage());
    }
  }
}
