package com.opspilot.attachment;

import java.io.IOException;
import java.io.InputStream;

/**
 * Where uploaded bytes live (D-078). Today a folder on disk; on AWS this becomes S3 (same interface), because a
 * container's own disk disappears when it is replaced.
 */
public interface FileStorage {

    void put(String key, byte[] bytes) throws IOException;

    InputStream get(String key) throws IOException;

    void delete(String key);
}
