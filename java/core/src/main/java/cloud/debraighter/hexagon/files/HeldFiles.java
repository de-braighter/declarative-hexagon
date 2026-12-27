package cloud.debraighter.hexagon.files;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.WatchService;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.util.List;
import java.util.Set;

/** The files of the port as a file system that only reads, so that whoever reads a {@link Path} reads them too. */
final class HeldFiles extends FileSystem {
  static final String SEPARATOR = "/";

  private final ApplicationFiles files;
  private final HeldFilesProvider provider = new HeldFilesProvider();

  HeldFiles(ApplicationFiles files) {
    this.files = files;
  }

  boolean isFile(HeldPath path) {
    return files.names().contains(path.name());
  }

  /** Whether a file lies below the path. A folder is nothing by itself, and the root is always one. */
  boolean isFolder(HeldPath path) {
    String name = path.name();
    return name.isEmpty() || files.names().stream().anyMatch(file -> file.startsWith(name + SEPARATOR));
  }

  byte[] content(HeldPath path) throws IOException {
    return files.content(path.name()).orElseThrow(() -> new NoSuchFileException(path.toString()));
  }

  /** What lies in the folder, without what lies below that, in the order of the names. */
  List<Path> in(HeldPath folder) {
    String start = folder.name().isEmpty() ? "" : folder.name() + SEPARATOR;
    return files.names().stream().filter(name -> name.startsWith(start))
        .map(name -> name.substring(start.length()).split(SEPARATOR, 2)[0]).distinct().sorted().map(folder::resolve).toList();
  }

  @Override
  public HeldFilesProvider provider() {
    return provider;
  }

  @Override
  public HeldPath getPath(String first, String... more) {
    String text = more.length == 0 ? first : first + SEPARATOR + String.join(SEPARATOR, more);
    return HeldPath.of(this, text);
  }

  @Override
  public String getSeparator() {
    return SEPARATOR;
  }

  @Override
  public Iterable<Path> getRootDirectories() {
    return List.of(getPath(SEPARATOR));
  }

  @Override
  public boolean isOpen() {
    return true;
  }

  @Override
  public boolean isReadOnly() {
    return true;
  }

  /** Nothing is open, so there is nothing to close. */
  @Override
  public void close() {}

  @Override
  public Iterable<FileStore> getFileStores() {
    return List.of();
  }

  @Override
  public Set<String> supportedFileAttributeViews() {
    return Set.of("basic");
  }

  @Override
  public PathMatcher getPathMatcher(String syntaxAndPattern) {
    throw new UnsupportedOperationException("These files are found by their names");
  }

  @Override
  public UserPrincipalLookupService getUserPrincipalLookupService() {
    throw new UnsupportedOperationException("These files belong to nobody");
  }

  @Override
  public WatchService newWatchService() {
    throw new UnsupportedOperationException("These files do not change");
  }
}
