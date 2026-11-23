package dev.spdmaker.api;

import java.io.IOException;
import java.io.InputStream;

/** Opens a mod-local asset. The caller closes the returned stream. */
public interface ResourceSource {
    InputStream open(String relativePath) throws IOException;
}
