package cn.com.vastbase.vastcortex.evaluation.probe;

import java.util.ArrayList;
import java.util.List;

/**
 * Langfuse 项目摘要。
 */
public class EvaluationProbeSummary {

    private int total;
    private List<ProjectItem> projects = new ArrayList<>();

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public List<ProjectItem> getProjects() {
        return projects;
    }

    public void setProjects(List<ProjectItem> projects) {
        if (projects == null) {
            this.projects = new ArrayList<>();
            return;
        }
        this.projects = projects;
    }

    public static class ProjectItem {
        private String id;
        private String name;
        /** 所属组织 id（官方 organization.id） */
        private String organizationId;
        /** 所属组织名（官方 organization.name） */
        private String organizationName;

        public ProjectItem() {
        }

        public ProjectItem(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getOrganizationId() {
            return organizationId;
        }

        public void setOrganizationId(String organizationId) {
            this.organizationId = organizationId;
        }

        public String getOrganizationName() {
            return organizationName;
        }

        public void setOrganizationName(String organizationName) {
            this.organizationName = organizationName;
        }
    }
}
