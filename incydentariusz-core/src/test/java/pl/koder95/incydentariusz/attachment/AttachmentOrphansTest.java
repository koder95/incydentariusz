package pl.koder95.incydentariusz.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AttachmentOrphansTest {

  @TempDir Path directory;

  private final AttachmentRepository repository = mock(AttachmentRepository.class);
  private AttachmentStorage storage;
  private AttachmentService service;

  @BeforeEach
  void setUp() {
    storage = new AttachmentStorage(new AttachmentProperties(directory.toString()));
    service = new AttachmentService(repository, storage, Clock.systemUTC());
  }

  @Test
  void deletesOnlyOldFilesWithoutEntry() throws IOException {
    Path known = file(true);
    Path orphan = file(true);
    Path fresh = file(false);
    Path foreign = age(Files.createFile(directory.resolve("lost+found.txt")));
    when(repository.known(anyCollection())).thenReturn(Set.of(known.getFileName().toString()));

    assertThat(service.deleteOrphans()).isEqualTo(1);
    assertThat(orphan).doesNotExist();
    assertThat(known).exists();
    assertThat(fresh).exists();
    assertThat(foreign).exists();
  }

  @Test
  void keepsEverythingWhenDatabaseKnowsNoFile() throws IOException {
    Path file = file(true);
    when(repository.known(anyCollection())).thenReturn(Set.of());
    assertThat(service.deleteOrphans()).isZero();
    assertThat(file).exists();
  }

  private Path file(boolean old) throws IOException {
    Path file =
        storage.path(storage.save(new ByteArrayInputStream(AttachmentFiles.pdf()), 100).name());
    return old ? age(file) : file;
  }

  private static Path age(Path file) throws IOException {
    return Files.setLastModifiedTime(
        file,
        FileTime.from(
            Instant.now().minus(AttachmentService.ORPHAN_AGE).minus(Duration.ofHours(1))));
  }
}
