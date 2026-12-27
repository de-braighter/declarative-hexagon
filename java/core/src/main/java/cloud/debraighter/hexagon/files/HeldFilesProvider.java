package cloud.debraighter.hexagon.files;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AccessMode;
import java.nio.file.CopyOption;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.ReadOnlyFileSystemException;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.FileAttributeView;
import java.nio.file.attribute.FileTime;
import java.nio.file.spi.FileSystemProvider;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What {@link java.nio.file.Files} asks of {@link HeldFiles}. It reads, and refuses everything else. */
final class HeldFilesProvider extends FileSystemProvider {
  @Override
  public String getScheme() {
    return "hexagon-held";
  }

  @Override
  public SeekableByteChannel newByteChannel(Path path, Set<? extends OpenOption> options, FileAttribute<?>... attributes)
      throws IOException {
    if (!Set.of(StandardOpenOption.READ).containsAll(options)) throw new ReadOnlyFileSystemException();
    HeldPath held = held(path);
    return new Content(ByteBuffer.wrap(held.getFileSystem().content(held)).asReadOnlyBuffer());
  }

  @Override
  public DirectoryStream<Path> newDirectoryStream(Path folder, DirectoryStream.Filter<? super Path> filter) throws IOException {
    HeldPath held = held(folder);
    if (!held.getFileSystem().isFolder(held)) throw new NotDirectoryException(folder.toString());
    List<Path> accepted = new ArrayList<>();
    for (Path path : held.getFileSystem().in(held)) {
      if (filter.accept(path)) accepted.add(path);
    }
    return new DirectoryStream<>() {
      @Override
      public Iterator<Path> iterator() throws DirectoryIteratorException {
        return accepted.iterator();
      }

      @Override
      public void close() {}
    };
  }

  @Override
  public void checkAccess(Path path, AccessMode... modes) throws IOException {
    held(path).toRealPath();
    if (!Set.of(AccessMode.READ).containsAll(List.of(modes))) throw new AccessDeniedException(path.toString());
  }

  @Override
  public <A extends BasicFileAttributes> A readAttributes(Path path, Class<A> type, LinkOption... options) throws IOException {
    if (type != BasicFileAttributes.class) throw new UnsupportedOperationException("These files have only basic attributes");
    HeldPath held = held(path);
    HeldFiles files = held.getFileSystem();
    if (files.isFile(held)) return type.cast(new Attributes(false, files.content(held).length));
    if (files.isFolder(held)) return type.cast(new Attributes(true, 0));
    throw new NoSuchFileException(path.toString());
  }

  @Override
  public Map<String, Object> readAttributes(Path path, String attributes, LinkOption... options) {
    throw new UnsupportedOperationException("These files give their attributes by their type");
  }

  @Override
  public <V extends FileAttributeView> V getFileAttributeView(Path path, Class<V> type, LinkOption... options) {
    return null;
  }

  @Override
  public boolean isSameFile(Path path, Path other) throws IOException {
    return path.equals(other) || other instanceof HeldPath && held(path).toRealPath().equals(other.toRealPath());
  }

  @Override
  public boolean isHidden(Path path) {
    return false;
  }

  @Override
  public FileStore getFileStore(Path path) {
    throw new UnsupportedOperationException("These files lie in no store of a disk");
  }

  @Override
  public FileSystem newFileSystem(URI uri, Map<String, ?> environment) {
    throw new UnsupportedOperationException("Ask ApplicationFiles for a path");
  }

  @Override
  public FileSystem getFileSystem(URI uri) {
    throw new UnsupportedOperationException("Ask ApplicationFiles for a path");
  }

  @Override
  public Path getPath(URI uri) {
    throw new UnsupportedOperationException("Ask ApplicationFiles for a path");
  }

  @Override
  public void createDirectory(Path folder, FileAttribute<?>... attributes) {
    throw new ReadOnlyFileSystemException();
  }

  @Override
  public void delete(Path path) {
    throw new ReadOnlyFileSystemException();
  }

  @Override
  public void copy(Path source, Path target, CopyOption... options) {
    throw new ReadOnlyFileSystemException();
  }

  @Override
  public void move(Path source, Path target, CopyOption... options) {
    throw new ReadOnlyFileSystemException();
  }

  @Override
  public void setAttribute(Path path, String attribute, Object value, LinkOption... options) {
    throw new ReadOnlyFileSystemException();
  }

  private static HeldPath held(Path path) {
    return (HeldPath) path; // the files ask the provider of their own paths only
  }

  /** What is known of a file or a folder. Nobody knows when it was written. */
  private record Attributes(boolean isDirectory, long size) implements BasicFileAttributes {
    private static final FileTime UNKNOWN = FileTime.fromMillis(0);

    @Override
    public boolean isRegularFile() {
      return !isDirectory;
    }

    @Override
    public boolean isSymbolicLink() {
      return false;
    }

    @Override
    public boolean isOther() {
      return false;
    }

    @Override
    public FileTime lastModifiedTime() {
      return UNKNOWN;
    }

    @Override
    public FileTime lastAccessTime() {
      return UNKNOWN;
    }

    @Override
    public FileTime creationTime() {
      return UNKNOWN;
    }

    @Override
    public Object fileKey() {
      return null;
    }
  }

  /** The bytes of one file, as {@link java.nio.file.Files} reads them. */
  private static final class Content implements SeekableByteChannel {
    private final ByteBuffer bytes;
    private boolean open = true;

    Content(ByteBuffer bytes) {
      this.bytes = bytes;
    }

    @Override
    public int read(ByteBuffer target) throws IOException {
      if (!open) throw new ClosedChannelException();
      if (!bytes.hasRemaining()) return -1;
      int count = Math.min(bytes.remaining(), target.remaining());
      target.put(bytes.slice(bytes.position(), count));
      bytes.position(bytes.position() + count);
      return count;
    }

    @Override
    public long position() {
      return bytes.position();
    }

    @Override
    public SeekableByteChannel position(long position) {
      bytes.position((int) Math.min(position, bytes.limit()));
      return this;
    }

    @Override
    public long size() {
      return bytes.limit();
    }

    @Override
    public int write(ByteBuffer source) {
      throw new NonWritableChannelException();
    }

    @Override
    public SeekableByteChannel truncate(long size) {
      throw new NonWritableChannelException();
    }

    @Override
    public boolean isOpen() {
      return open;
    }

    @Override
    public void close() {
      open = false;
    }
  }
}
