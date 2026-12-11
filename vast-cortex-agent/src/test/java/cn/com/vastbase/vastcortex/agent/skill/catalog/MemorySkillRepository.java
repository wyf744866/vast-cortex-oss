package cn.com.vastbase.vastcortex.agent.skill.catalog;

import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.repository.AgentSkillRepositoryInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 测试用内存技能仓库。
 */
public final class MemorySkillRepository implements AgentSkillRepository {

    private final Map<String, AgentSkill> skills = new LinkedHashMap<>();
    private boolean writeable = true;
    private final String source;

    public MemorySkillRepository(String source) {
        this.source = source;
    }

    @Override
    public AgentSkill getSkill(String name) {
        return skills.get(name);
    }

    @Override
    public List<String> getAllSkillNames() {
        return new ArrayList<>(skills.keySet());
    }

    @Override
    public List<AgentSkill> getAllSkills() {
        return new ArrayList<>(skills.values());
    }

    @Override
    public boolean save(List<AgentSkill> toSave, boolean overwrite) {
        if (!writeable) {
            return false;
        }
        for (AgentSkill skill : toSave) {
            if (!overwrite && skills.containsKey(skill.getName())) {
                continue;
            }
            skills.put(skill.getName(), skill);
        }
        return true;
    }

    @Override
    public boolean delete(String name) {
        if (!writeable) {
            return false;
        }
        return skills.remove(name) != null;
    }

    @Override
    public boolean skillExists(String name) {
        return skills.containsKey(name);
    }

    @Override
    public AgentSkillRepositoryInfo getRepositoryInfo() {
        return new AgentSkillRepositoryInfo("memory", source, writeable);
    }

    @Override
    public String getSource() {
        return source;
    }

    @Override
    public void setWriteable(boolean writeable) {
        this.writeable = writeable;
    }

    @Override
    public boolean isWriteable() {
        return writeable;
    }
}
