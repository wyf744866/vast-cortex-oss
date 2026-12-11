package cn.com.vastbase.vastcortex.agent.skill.catalog;

import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.AgentSkillRepositoryInfo;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * effective 视图按租户缓存：热路径不再每轮全表读；写后失效重建。
 */
class OverlaySkillCatalogTest {

    @Test
    void sameTenantReadsRepositoriesOnceUntilInvalidated() {
        CountingRepository bundled = new CountingRepository(new MemorySkillRepository("bundled"));
        CountingRepository runtime = new CountingRepository(new MemorySkillRepository("runtime"));
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, runtime);

        catalog.mapEffective("t1");
        catalog.mapEffective("t1");
        catalog.listEffective("t1");

        assertEquals(1, bundled.getAllSkillsCalls);
        assertEquals(1, runtime.getAllSkillsCalls);

        catalog.invalidateEffectiveCache();
        catalog.mapEffective("t1");

        assertEquals(2, bundled.getAllSkillsCalls);
        assertEquals(2, runtime.getAllSkillsCalls);
    }

    @Test
    void mapEffectiveReturnsPrivateCopy() {
        MemorySkillRepository bundled = new MemorySkillRepository("bundled");
        bundled.save(List.of(skill("sk", true)), true);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        Map<String, OverlaySkillCatalog.SkillView> first = catalog.mapEffective(null);
        first.remove("sk");

        assertTrue(catalog.mapEffective(null).containsKey("sk"));
    }

    @Test
    void tenantsAreCachedIndependently() {
        CountingRepository bundled = new CountingRepository(new MemorySkillRepository("bundled"));
        bundled.save(List.of(skill("shared", true)), true);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        catalog.mapEffective("t1");
        catalog.mapEffective("t1");
        catalog.mapEffective("t2");
        catalog.mapEffective("t2");

        assertEquals(2, bundled.getAllSkillsCalls);
    }

    @Test
    void invalidateReloadsDeletedSkill() {
        MemorySkillRepository bundled = new MemorySkillRepository("bundled");
        bundled.save(List.of(skill("sk", true)), true);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        assertEquals(true, catalog.getEffective("sk", null).enabled());

        bundled.delete("sk");
        catalog.invalidateEffectiveCache();

        assertNull(catalog.getEffective("sk", null));
    }

    @Test
    void getEffectiveDoesNotMutateCache() {
        MemorySkillRepository bundled = new MemorySkillRepository("bundled");
        bundled.save(List.of(skill("sk", true)), true);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);

        assertEquals("sk", catalog.getEffective("sk", null).name());
        assertTrue(catalog.mapEffective(null).containsKey("sk"));
    }

    private static AgentSkill skill(String name, boolean enabled) {
        Map<String, Object> meta = new HashMap<>();
        meta.put(SkillMetadata.NAME_KEY, name);
        meta.put(SkillMetadata.DESCRIPTION_KEY, name);
        meta.put(SkillMetadata.ENABLED_KEY, enabled);
        return AgentSkill.builder()
                .name(name)
                .description(name)
                .skillContent("# " + name)
                .source("bundled")
                .metadata(SkillMetadata.normalize(meta))
                .build();
    }

    private static final class CountingRepository implements AgentSkillRepository {

        private final AgentSkillRepository delegate;
        private int getAllSkillsCalls;

        private CountingRepository(AgentSkillRepository delegate) {
            this.delegate = delegate;
        }

        @Override
        public AgentSkill getSkill(String name) {
            return delegate.getSkill(name);
        }

        @Override
        public List<String> getAllSkillNames() {
            return delegate.getAllSkillNames();
        }

        @Override
        public List<AgentSkill> getAllSkills() {
            getAllSkillsCalls++;
            return delegate.getAllSkills();
        }

        @Override
        public boolean save(List<AgentSkill> toSave, boolean overwrite) {
            return delegate.save(toSave, overwrite);
        }

        @Override
        public boolean delete(String name) {
            return delegate.delete(name);
        }

        @Override
        public boolean skillExists(String name) {
            return delegate.skillExists(name);
        }

        @Override
        public AgentSkillRepositoryInfo getRepositoryInfo() {
            return delegate.getRepositoryInfo();
        }

        @Override
        public String getSource() {
            return delegate.getSource();
        }

        @Override
        public void setWriteable(boolean writeable) {
            delegate.setWriteable(writeable);
        }

        @Override
        public boolean isWriteable() {
            return delegate.isWriteable();
        }
    }
}
