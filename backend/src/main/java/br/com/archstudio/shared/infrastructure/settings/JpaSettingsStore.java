package br.com.archstudio.shared.infrastructure.settings;

import br.com.archstudio.shared.application.port.SettingsStore;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Repository
@Transactional
class JpaSettingsStore implements SettingsStore {

    @Entity(name = "ApplicationSettings")
    @Table(name = "application_settings")
    static class SettingEntity {
        @Id
        public String key;
        @JdbcTypeCode(SqlTypes.JSON)
        public Map<String, Object> value;
        public Instant updatedAt;
    }

    private final EntityManager em;
    private final JsonMapper json;
    private final Clock clock;

    JpaSettingsStore(EntityManager em, JsonMapper json, Clock clock) {
        this.em = em;
        this.json = json;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public <T> Optional<T> get(String key, Class<T> type) {
        return Optional.ofNullable(em.find(SettingEntity.class, key)).map(e -> json.convertValue(e.value, type));
    }

    @Override
    @SuppressWarnings("unchecked")
    public void put(String key, Object value) {
        SettingEntity entity = new SettingEntity();
        entity.key = key;
        entity.value = json.convertValue(value, Map.class);
        entity.updatedAt = clock.instant();
        em.merge(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> all() {
        Map<String, Object> result = new TreeMap<>();
        em.createQuery("from ApplicationSettings", SettingEntity.class).getResultList()
                .forEach(e -> result.put(e.key, e.value));
        return result;
    }
}
