package schematicfastload;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Size and modification time of a file, used to notice when a schematic changed between scans. */
public record FileStamp(long size, long modifiedMillis) {

    public static FileStamp of(Path file) throws IOException {
        return new FileStamp(Files.size(file), Files.getLastModifiedTime(file).toMillis());
    }
}
