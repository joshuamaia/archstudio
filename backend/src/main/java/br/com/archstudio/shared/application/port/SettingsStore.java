package br.com.archstudio.shared.application.port;

import java.util.Map;
import java.util.Optional;

/** Small key-value store for application preferences. Never used for secrets. */
public interface SettingsStore {

    <T> Optional<T> get(String key, Class<T> type);

    void put(String key, Object value);

    Map<String, Object> all();
}
