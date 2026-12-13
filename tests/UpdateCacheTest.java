package com.focuslock.app;

import java.nio.file.Files;
import java.nio.file.Path;

public final class UpdateCacheTest {
    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("focus-update-test");
        try {
            String[] names = {"Focus-Lock-1.10.51.apk","Focus-Lock-1.9.99.apk","release-469.apk",
                "Focus-Lock-1.10.52.apk","Focus-Lock-1.11.0.apk","Focus-Lock-2.0.0.apk",
                "another.apk","notes.txt","Focus-Lock-invalid.apk"};
            for (String name : names) Files.createFile(folder.resolve(name));
            UpdateCache.prune(folder.toFile(), "unknown");
            for (String name : names) if (!Files.exists(folder.resolve(name))) throw new AssertionError(name);
            UpdateCache.prune(folder.toFile(), "1.10.50");
            if (!Files.exists(folder.resolve(names[0]))) throw new AssertionError("Pending installer removed");
            UpdateCache.prune(folder.toFile(), "1.10.51");
            UpdateCache.prune(folder.toFile(), "1.10.51");
            for (int i=0; i<names.length; i++) {
                if (Files.exists(folder.resolve(names[i])) != (i >= 3)) throw new AssertionError(names[i]);
            }
        } finally {
            try (var contents = Files.list(folder)) {
                for (Path p : contents.toList()) Files.delete(p);
            }
            Files.delete(folder);
        }
        System.out.println("Update cache cleanup, pending installs and unrelated files passed");
    }
}
