package cloud.debraighter.hexagon.files;

import java.io.IOException;
import java.net.URI;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.ProviderMismatchException;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** A path among the files of the port, written with slashes. The relative ones start at the root. */
final class HeldPath implements Path {
  private static final String HERE = ".";
  private static final String UP = "..";

  private final HeldFiles files;
  private final boolean absolute;
  private final List<String> names;

  private HeldPath(HeldFiles files, boolean absolute, List<String> names) {
    this.files = files;
    this.absolute = absolute;
    this.names = names;
  }

  static HeldPath of(HeldFiles files, String text) {
    List<String> names = Stream.of(text.split(HeldFiles.SEPARATOR)).filter(name -> !name.isEmpty()).toList();
    // An empty path has one empty name, as the paths of the disk have it.
    boolean absolute = text.startsWith(HeldFiles.SEPARATOR);
    return new HeldPath(files, absolute, names.isEmpty() && !absolute ? List.of("") : names);
  }

  /** The name by which the port knows the file, without a slash before it. */
  String name() {
    return String.join(HeldFiles.SEPARATOR, toAbsolutePath().normalize().names);
  }

  private HeldPath with(boolean absolute, List<String> names) {
    return new HeldPath(files, absolute, List.copyOf(names));
  }

  private boolean isEmpty() {
    return !absolute && names.equals(List.of(""));
  }

  private HeldPath own(Path other) {
    if (other instanceof HeldPath held && held.files == files) return held;
    throw new ProviderMismatchException();
  }

  @Override
  public HeldFiles getFileSystem() {
    return files;
  }

  @Override
  public boolean isAbsolute() {
    return absolute;
  }

  @Override
  public HeldPath getRoot() {
    return absolute ? with(true, List.of()) : null;
  }

  @Override
  public HeldPath getFileName() {
    return names.isEmpty() ? null : with(false, List.of(names.getLast()));
  }

  @Override
  public HeldPath getParent() {
    if (names.isEmpty() || !absolute && names.size() == 1) return null;
    return with(absolute, names.subList(0, names.size() - 1));
  }

  @Override
  public int getNameCount() {
    return names.size();
  }

  @Override
  public HeldPath getName(int index) {
    if (index < 0 || index >= names.size()) throw new IllegalArgumentException("There is no name " + index + " in " + this);
    return with(false, List.of(names.get(index)));
  }

  @Override
  public HeldPath subpath(int beginIndex, int endIndex) {
    if (beginIndex < 0 || endIndex > names.size() || beginIndex >= endIndex) {
      throw new IllegalArgumentException("There are no names " + beginIndex + " to " + endIndex + " in " + this);
    }
    return with(false, names.subList(beginIndex, endIndex));
  }

  @Override
  public boolean startsWith(Path other) {
    return other instanceof HeldPath held && held.files == files && held.absolute == absolute
        && held.names.size() <= names.size() && names.subList(0, held.names.size()).equals(held.names);
  }

  @Override
  public boolean endsWith(Path other) {
    if (!(other instanceof HeldPath held) || held.files != files || held.names.size() > names.size()) return false;
    if (held.absolute) return equals(held);
    return names.subList(names.size() - held.names.size(), names.size()).equals(held.names);
  }

  @Override
  public HeldPath normalize() {
    List<String> kept = new ArrayList<>();
    for (String name : names) {
      boolean leadsBack = !kept.isEmpty() && !kept.getLast().equals(UP);
      if (name.equals(HERE)) continue;
      if (!name.equals(UP)) kept.add(name);
      else if (leadsBack) kept.removeLast();
      else if (!absolute) kept.add(name);
    }
    return with(absolute, kept.isEmpty() && !absolute ? List.of("") : kept);
  }

  @Override
  public HeldPath resolve(Path other) {
    HeldPath held = own(other);
    if (held.absolute || isEmpty()) return held;
    if (held.isEmpty()) return this;
    return with(absolute, Stream.concat(names.stream(), held.names.stream()).toList());
  }

  @Override
  public HeldPath relativize(Path other) {
    HeldPath held = own(other);
    if (held.absolute != absolute) throw new IllegalArgumentException("One of the paths starts at the root, the other does not");
    List<String> start = isEmpty() ? List.of() : names;
    List<String> end = held.isEmpty() ? List.of() : held.names;
    int shared = 0;
    while (shared < Math.min(start.size(), end.size()) && start.get(shared).equals(end.get(shared))) shared++;
    List<String> way = new ArrayList<>(Collections.nCopies(start.size() - shared, UP));
    way.addAll(end.subList(shared, end.size()));
    return with(false, way.isEmpty() ? List.of("") : way);
  }

  @Override
  public URI toUri() {
    throw new UnsupportedOperationException("Only this process knows " + this);
  }

  @Override
  public HeldPath toAbsolutePath() {
    return absolute ? this : with(true, isEmpty() ? List.of() : names);
  }

  @Override
  public HeldPath toRealPath(LinkOption... options) throws IOException {
    HeldPath real = toAbsolutePath().normalize();
    if (!files.isFile(real) && !files.isFolder(real)) throw new NoSuchFileException(toString());
    return real;
  }

  @Override
  public WatchKey register(WatchService watcher, WatchEvent.Kind<?>[] events, WatchEvent.Modifier... modifiers) {
    throw new UnsupportedOperationException("These files do not change");
  }

  @Override
  public int compareTo(Path other) {
    return toString().compareTo(own(other).toString());
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof HeldPath held && held.files == files && held.absolute == absolute && held.names.equals(names);
  }

  @Override
  public int hashCode() {
    return Objects.hash(absolute, names);
  }

  @Override
  public String toString() {
    return (absolute ? HeldFiles.SEPARATOR : "") + String.join(HeldFiles.SEPARATOR, names);
  }
}
