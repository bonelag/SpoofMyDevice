package com.devicespooflab.hooks;

import static org.junit.Assert.*;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/** Verify the compiled bootstrap boundary without loading Android/Xposed runtime classes. */
public class ModuleEntryBoundaryTest {
    private static final String PREFIX = "com/devicespooflab/hooks/";
    private static final List<String> ENTRY_CLASSES = List.of("ModuleEntry", "ModuleEntry$LifecycleSession",
        "ModuleEntry$LifecycleSession$1", "ModuleEntry$LifecycleSession$2", "ModuleEntry$LifecycleSession$3", "ModuleEntry$BootPropertyReader");
    private static final Set<String> SMALL_HELPERS = Set.of(PREFIX + "utils/ApplicationHookCoordinator",
        PREFIX + "utils/HookSafetyPolicy");

    @Test public void compiledBootstrapCannotResolveIdentityOrUiRuntimeTypes() throws IOException {
        for (String name : ENTRY_CLASSES) {
            ClassFile file = readClass(name);
            for (String reference : file.classReferences) {
                assertAllowedType(name, reference);
            }
            for (String constant : file.utf8) {
                if (constant == null) continue;
                // Field/method descriptors can carry types absent from CONSTANT_Class rows.
                int offset = 0;
                while ((offset = constant.indexOf("L" + PREFIX, offset)) >= 0) {
                    int end = constant.indexOf(';', offset);
                    if (end < 0) break;
                    String type = constant.substring(offset + 1, end);
                    int generic = type.indexOf('<');
                    if (generic >= 0) type = type.substring(0, generic);
                    assertAllowedType(name, type);
                    offset++;
                }
            }
        }
    }

    @Test public void moduleEntryHasNoStaticInitializer() throws IOException {
        assertFalse("LSPosed entry loading must not initialize SDK/configuration/identity state",
            readClass("ModuleEntry").methods.contains("<clinit>"));
    }

    @Test public void legacyAssetSelectsOnlyTheBootstrap() throws IOException {
        Path directory = Path.of(System.getProperty("user.dir"));
        Path asset = directory.resolve("src/main/assets/xposed_init");
        if (!Files.isRegularFile(asset)) asset = directory.resolve("app/src/main/assets/xposed_init");
        assertEquals(List.of("com.devicespooflab.hooks.ModuleEntry"), Files.readAllLines(asset));
    }

    private static void assertAllowedType(String owner, String type) {
        if (!type.startsWith(PREFIX)) return;
        boolean entry = type.equals(PREFIX + "ModuleEntry") || type.startsWith(PREFIX + "ModuleEntry$");
        assertTrue(owner + " directly references deferred runtime type " + type,
            entry || SMALL_HELPERS.contains(type));
    }

    private static ClassFile readClass(String name) throws IOException {
        String resource = "/" + PREFIX + name + ".class";
        InputStream stream = ModuleEntryBoundaryTest.class.getResourceAsStream(resource);
        assertNotNull("Missing compiled bootstrap " + resource, stream);
        try (DataInputStream input = new DataInputStream(stream)) {
            assertEquals(0xCAFEBABE, input.readInt());
            input.readUnsignedShort();
            input.readUnsignedShort();
            int count = input.readUnsignedShort();
            String[] utf8 = new String[count];
            List<Integer> classes = new ArrayList<>();
            for (int index = 1; index < count; index++) {
                switch (input.readUnsignedByte()) {
                    case 1 -> utf8[index] = input.readUTF();
                    case 7 -> classes.add(input.readUnsignedShort());
                    case 3, 4, 9, 10, 11, 12, 17, 18 -> input.skipNBytes(4);
                    case 5, 6 -> { input.skipNBytes(8); index++; }
                    case 8, 16, 19, 20 -> input.skipNBytes(2);
                    case 15 -> input.skipNBytes(3);
                    default -> throw new IOException("Unknown classfile constant tag");
                }
            }
            List<String> references = new ArrayList<>();
            for (int index : classes) references.add(utf8[index]);
            input.skipNBytes(6);
            input.skipNBytes(2L * input.readUnsignedShort());
            readMembers(input, utf8, null);
            List<String> methods = new ArrayList<>();
            readMembers(input, utf8, methods);
            return new ClassFile(utf8, references, methods);
        }
    }

    private static void readMembers(DataInputStream input, String[] utf8, List<String> names) throws IOException {
        int count = input.readUnsignedShort();
        for (int index = 0; index < count; index++) {
            input.readUnsignedShort();
            int name = input.readUnsignedShort();
            input.readUnsignedShort();
            if (names != null) names.add(utf8[name]);
            int attributes = input.readUnsignedShort();
            for (int attribute = 0; attribute < attributes; attribute++) {
                input.readUnsignedShort();
                input.skipNBytes(Integer.toUnsignedLong(input.readInt()));
            }
        }
    }

    private record ClassFile(String[] utf8, List<String> classReferences, List<String> methods) { }
}
