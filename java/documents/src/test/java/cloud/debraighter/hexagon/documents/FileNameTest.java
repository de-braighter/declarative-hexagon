package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.FileName;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** The shared names of files of conformance/documents, which the build for Node.js answers too. */
class FileNameTest {
  @TestFactory
  Stream<DynamicTest> namesTheFileByTheTitleOfItsDocument() throws IOException {
    List<Map<String, String>> cases = new ObjectMapper().readValue(Path.of("../../conformance/documents/file-names.json").toFile(), new TypeReference<>() {});
    return cases.stream().map(one -> DynamicTest.dynamicTest("the title \"" + one.get("title") + "\"",
        () -> assertEquals(one.get("disposition"), FileName.disposition(one.get("title"), one.get("extension")))));
  }
}
