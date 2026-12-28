package br.com.archstudio.versioning.domain.service;

import br.com.archstudio.shared.domain.model.ArchitectureModel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Content hash of a model. Records and sorted property maps give a stable textual form. */
public final class ModelHash {

    private ModelHash() {
    }

    public static String sha256(ArchitectureModel model) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(model.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
