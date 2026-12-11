package cn.com.vastbase.vastcortex.rag.corpus.store;

import java.nio.file.Path;
import java.util.Objects;

/**
 * 场景库目录内的单个语料文件引用（相对路径 + 绝对路径）。
 */
public record CorpusFileRef(String relativePath, Path absolutePath) {

    public CorpusFileRef {
        Objects.requireNonNull(relativePath, "relativePath");
        Objects.requireNonNull(absolutePath, "absolutePath");
    }

    public String fileName() {
        return absolutePath.getFileName().toString();
    }

    public String extension() {
        String name = fileName();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return "";
        }
        return name.substring(dot + 1).toLowerCase();
    }
}
