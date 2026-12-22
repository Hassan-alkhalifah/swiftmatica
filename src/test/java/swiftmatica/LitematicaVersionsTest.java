package swiftmatica;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The jar is compiled against the newest Litematica but also has to run with an older one, where a missing method would only
 * show up while playing. build.py runs these tests once with each version.
 */
class LitematicaVersionsTest {
    private static final String LITEMATICA_AND_MALILIB = "fi/dy/masa/";
    /** Only used when Litematica has lines with a width. */
    private static final String NEWER_ONLY = "fi/dy/masa/litematica/render/schematic/WideOutlines";

    private static Path ownClasses() throws URISyntaxException {
        return Path.of(Swiftmatica.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private static ClassModel read(String name) throws IOException {
        try (InputStream in = LitematicaVersionsTest.class.getResourceAsStream("/" + name + ".class")) {
            return in == null ? null : ClassFile.of().parse(in.readAllBytes());
        }
    }

    private static boolean hasMember(String owner, String name, String type) throws IOException {
        ClassModel model = read(owner);
        if (model == null) {
            return false;
        }
        if (model.methods().stream().anyMatch(m -> m.methodName().equalsString(name) && m.methodType().equalsString(type))
                || model.fields().stream().anyMatch(f -> f.fieldName().equalsString(name) && f.fieldType().equalsString(type))) {
            return true;
        }
        List<ClassEntry> parents = new ArrayList<>(model.interfaces());
        model.superclass().ifPresent(parents::add);
        for (ClassEntry parent : parents) {
            if (hasMember(parent.asInternalName(), name, type)) {
                return true;
            }
        }
        return false;
    }

    static boolean installedHasWideOutlines() throws IOException {
        return read("fi/dy/masa/litematica/render/schematic/OverlayRenderType").fields().stream()
                .anyMatch(f -> f.fieldName().equalsString("FAKE_OUTLINE"));
    }

    @Test
    @DisplayName("every Litematica and MaLiLib member the mod uses exists in the installed version")
    void usedMembersExist() throws Exception {
        Path root = ownClasses();
        List<String> missing = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
                ClassModel model = ClassFile.of().parse(file);
                if (model.thisClass().asInternalName().equals(NEWER_ONLY) && !installedHasWideOutlines()) {
                    continue;
                }
                for (PoolEntry entry : model.constantPool()) {
                    if (entry instanceof MemberRefEntry member && member.owner().asInternalName().startsWith(LITEMATICA_AND_MALILIB)) {
                        checked++;
                        if (!hasMember(member.owner().asInternalName(), member.name().stringValue(), member.type().stringValue())) {
                            missing.add(root.relativize(file) + " -> " + member.owner().asInternalName() + "." + member.name() + member.type());
                        }
                    }
                }
            }
        }
        assertEquals(List.of(), missing);
        assertFalse(checked < 100, "only " + checked + " members were checked");
    }

    @Test
    @DisplayName("the version that corrects blocks in every old build is recognised")
    void recognisesOldFixers() throws IOException {
        assertEquals(!installedHasWideOutlines(), LitematicaFixers.IGNORE_FILE_VERSION);
    }
}
