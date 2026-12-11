package cn.com.vastbase.vastcortex.agent.skill.catalog;

import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.repository.ClasspathSkillRepository;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BundledSkillRepositoryTest {

    @Test
    void exposesKnowledgeQaWithoutPlaceholder() throws IOException {
        ClasspathSkillRepository repo = new ClasspathSkillRepository("skills");
        List<AgentSkill> skills = repo.getAllSkills();
        assertTrue(skills.stream().anyMatch(skill -> "knowledge-qa".equals(skill.getName())));
        assertFalse(skills.stream().anyMatch(skill -> "placeholder".equals(skill.getName())));
    }

    @Test
    void knowledgeQaDoesNotDeclareKnowledgeCorpora() throws IOException {
        ClasspathSkillRepository repo = new ClasspathSkillRepository("skills");
        AgentSkill knowledgeQa = repo.getAllSkills().stream()
                .filter(skill -> "knowledge-qa".equals(skill.getName()))
                .findFirst()
                .orElseThrow();
        assertTrue(SkillMetadata.knowledgeCorpora(knowledgeQa.getMetadata()).isEmpty());
    }
}
