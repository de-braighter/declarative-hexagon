package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Storage;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javax.sql.DataSource;

/** Makes the tables that are missing and says nothing about the others, because they may belong to somebody else. */
final class MissingTables implements Storage {
  private final DataSource dataSource;
  private List<Resource> resources = List.of();

  MissingTables(DataSource dataSource) {
    this.dataSource = dataSource;
  }

  @Override
  public List<String> check(Path migrations, List<Resource> resources) {
    return migrations == null ? List.of()
        : List.of("migrations: this application does not own its database, so somebody else has to change the tables");
  }

  @Override
  public List<String> prepare(Path migrations, List<Resource> resources) {
    this.resources = resources;
    return List.of();
  }

  @Override
  public void commit() {
    Map<String, String> ids = resources.stream()
        .collect(Collectors.toMap(Resource::table, resource -> resource.columns().get("id"), (one, other) -> one));
    try (var connection = dataSource.getConnection()) {
      Sql sql = Sql.on(connection);
      for (var table : Migrations.wanted(resources).entrySet()) {
        sql.makeTable(table.getKey(), table.getValue(), ids.get(table.getKey()));
      }
      if (resources.stream().anyMatch(resource -> !resource.numbers().isEmpty())) Numbers.make(sql);
      if (resources.stream().anyMatch(resource -> resource.files() != null)) FileContents.make(sql);
      for (Resource resource : resources) {
        if (!resource.tracksRevision()) continue;
        String table = Sql.name(resource.table());
        String revision = Sql.name(Resource.REVISION_COLUMN);
        sql.execute("alter table " + table + " add column if not exists " + revision + " " + sql.dialect().column("string"));
        // Rows from before have no revision yet, and a caller could not name them.
        sql.execute("update " + table + " set " + revision + " = '0' where " + revision + " is null");
      }
    } catch (SQLException e) {
      throw new IllegalStateException("The tables could not be made: " + e.getMessage(), e);
    }
  }
}
