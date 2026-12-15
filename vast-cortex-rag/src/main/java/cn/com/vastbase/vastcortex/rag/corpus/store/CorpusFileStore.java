package cn.com.vastbase.vastcortex.rag.corpus.store;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 场景库语料目录读写：扫描、单文件导入、zip 批量导入。禁止路径穿越。
 */
@Component
public class CorpusFileStore {

    private static final Logger log = LoggerFactory.getLogger(CorpusFileStore.class);

    /**
     * 递归扫描目录下可被 ingest 的普通文件（不含符号链接），按相对路径排序。
     */
    public List<CorpusFileRef> scan(Path corpusDir, ChunkPolicyType chunkPolicyType) throws IOException {
        Path normalizedRoot = normalizeCorpusRoot(corpusDir);
        if (!Files.isDirectory(normalizedRoot)) {
            return List.of();
        }
        ChunkPolicyType policy = effectiveChunkPolicy(chunkPolicyType);
        List<CorpusFileRef> refs = new ArrayList<>();
        Files.walkFileTree(normalizedRoot, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (!isIngestibleVisitFile(normalizedRoot, file, attrs, policy)) {
                    return FileVisitResult.CONTINUE;
                }
                String relative = normalizedRoot.relativize(file).toString().replace('\\', '/');
                refs.add(new CorpusFileRef(relative, file));
                return FileVisitResult.CONTINUE;
            }
        });
        refs.sort((a, b) -> a.relativePath().compareTo(b.relativePath()));
        return List.copyOf(refs);
    }

    /**
     * 统计目录下可被 ingest 的语料文件数：按 {@link ChunkPolicyType} 允许的扩展名过滤，跳过隐藏路径与临时文件。
     */
    public int countFiles(Path corpusDir, ChunkPolicyType chunkPolicyType) throws IOException {
        return scan(corpusDir, chunkPolicyType).size();
    }

    public Path ensureCorpusDirectory(Path knowledgeRoot, String directoryName) throws IOException {
        Path root = knowledgeRoot.toAbsolutePath().normalize();
        Path corpusDir = resolveUnderRoot(root, directoryName);
        Files.createDirectories(corpusDir);
        return corpusDir;
    }

    /**
     * 删除语料目录下单个相对路径文件（禁止路径穿越）。
     */
    public void deleteFile(Path corpusDir, String relativePath) throws IOException {
        Path target = resolveImportTarget(corpusDir, relativePath);
        Files.deleteIfExists(target);
    }

    public void deleteCorpusDirectory(Path knowledgeRoot, String directoryName) throws IOException {
        Path root = knowledgeRoot.toAbsolutePath().normalize();
        Path corpusDir = resolveUnderRoot(root, directoryName);
        if (!Files.exists(corpusDir)) {
            return;
        }
        Files.walkFileTree(corpusDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                if (!dir.equals(root)) {
                    Files.delete(dir);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /**
     * 单文件导入：不支持扩展名整请求拒绝。
     */
    public CorpusImportResult importFile(
            Path corpusDir,
            String originalFileName,
            InputStream content,
            long contentLength,
            ChunkPolicyType chunkPolicyType) throws IOException {
        validateFileSize(contentLength);
        String safeName = sanitizeFileName(originalFileName);
        if (isHiddenOrTempRelativePath(safeName)) {
            throw new VastCortexBadRequestException("hidden or temporary file names are not allowed: " + safeName);
        }
        String ext = extensionOf(safeName);
        if (!isAllowedExtension(ext, chunkPolicyType)) {
            throw new VastCortexBadRequestException(
                    "unsupported file extension for chunk policy " + chunkPolicyType + ": ." + ext);
        }
        Path target = resolveImportTarget(corpusDir, safeName);
        Files.createDirectories(target.getParent());
        Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
        return new CorpusImportResult(List.of(safeName), List.of());
    }

    /**
     * zip 导入：不支持扩展名按条跳过，其余落盘。
     */
    public CorpusImportResult importZip(
            Path corpusDir,
            InputStream zipStream,
            ChunkPolicyType chunkPolicyType) throws IOException {
        return importZip(corpusDir, zipStream, chunkPolicyType, Set.of());
    }

    /**
     * @param busyRelativePaths 处理中不可覆盖的相对路径；命中则跳过并带原因
     */
    public CorpusImportResult importZip(
            Path corpusDir,
            InputStream zipStream,
            ChunkPolicyType chunkPolicyType,
            Set<String> busyRelativePaths) throws IOException {
        Path normalizedRoot = normalizeCorpusRoot(corpusDir);
        Set<String> busy = busyRelativePaths == null ? Set.of() : busyRelativePaths;
        List<String> imported = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<Path> writtenPaths = new ArrayList<>();
        long totalBytes = 0L;
        Set<String> seenPaths = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(zipStream)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String entryName = entry.getName().replace('\\', '/');
                if (entryName.contains("..") || entryName.startsWith("/")) {
                    skipped.add(entryName + " (path traversal)");
                    continue;
                }
                // 与落盘 Path.normalize 对齐，避免 docs//a.pdf 台账与 scan 路径不一致被对账删掉
                String relativeStored = normalizeRelativePath(entryName);
                if (relativeStored.isBlank()) {
                    skipped.add(entryName + " (invalid path)");
                    continue;
                }
                if (isHiddenOrTempRelativePath(relativeStored)) {
                    skipped.add(entryName + " (hidden or temp file)");
                    continue;
                }
                if (busy.contains(relativeStored)) {
                    skipped.add(entryName + " (file is being processed)");
                    continue;
                }
                String fileName = Path.of(relativeStored).getFileName().toString();
                String ext = extensionOf(fileName);
                if (!isAllowedExtension(ext, chunkPolicyType)) {
                    skipped.add(entryName + " (unsupported extension)");
                    continue;
                }
                if (!seenPaths.add(relativeStored)) {
                    skipped.add(entryName + " (duplicate)");
                    continue;
                }
                long entrySize = entry.getSize();
                if (entrySize >= 0) {
                    if (entrySize > CorpusFileStoreConstants.IMPORT_MAX_FILE_SIZE_BYTES) {
                        skipped.add(entryName + " (file too large)");
                        continue;
                    }
                    if (totalBytes + entrySize > CorpusFileStoreConstants.IMPORT_MAX_TOTAL_BYTES) {
                        throw new VastCortexBadRequestException(
                                "import total exceeds max size "
                                        + CorpusFileStoreConstants.IMPORT_MAX_TOTAL_BYTES + " bytes");
                    }
                }
                Path target = resolveImportTarget(normalizedRoot, relativeStored);
                try {
                    long copied = copyZipEntry(zis, target);
                    totalBytes += copied;
                    validateTotalSize(totalBytes);
                    writtenPaths.add(target);
                    imported.add(relativeStored);
                } catch (VastCortexBadRequestException e) {
                    if (entrySize < 0) {
                        skipped.add(entryName + " (file too large)");
                        continue;
                    }
                    throw e;
                }
            }
        } catch (RuntimeException | IOException e) {
            rollbackWrittenFiles(writtenPaths);
            if (e instanceof IOException io) {
                throw io;
            }
            if (e instanceof VastCortexBadRequestException bad) {
                throw bad;
            }
            throw new IOException("zip import failed: " + e.getMessage(), e);
        }
        return new CorpusImportResult(imported, skipped);
    }

    private static long copyZipEntry(InputStream in, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        long copied = 0L;
        byte[] buffer = new byte[CorpusFileStoreConstants.ZIP_COPY_BUFFER_BYTES];
        try (OutputStream out = Files.newOutputStream(target)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                copied += read;
                if (copied > CorpusFileStoreConstants.IMPORT_MAX_FILE_SIZE_BYTES) {
                    Files.deleteIfExists(target);
                    throw new VastCortexBadRequestException(
                            "file exceeds max size "
                                    + CorpusFileStoreConstants.IMPORT_MAX_FILE_SIZE_BYTES + " bytes");
                }
                out.write(buffer, 0, read);
            }
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(target);
            throw e;
        }
        return copied;
    }

    private static void rollbackWrittenFiles(List<Path> writtenPaths) {
        for (Path path : writtenPaths) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException e) {
                log.warn("Failed to rollback imported file {}: {}", path, e.getMessage());
            }
        }
    }

    private static ChunkPolicyType effectiveChunkPolicy(ChunkPolicyType chunkPolicyType) {
        if (chunkPolicyType == null) {
            return ChunkPolicyType.GENERIC_TOKEN;
        }
        return chunkPolicyType;
    }

    private static boolean isIngestibleVisitFile(
            Path normalizedRoot,
            Path file,
            BasicFileAttributes attrs,
            ChunkPolicyType policy) {
        if (!attrs.isRegularFile()) {
            return false;
        }
        String relative = normalizedRoot.relativize(file).toString().replace('\\', '/');
        if (isHiddenOrTempRelativePath(relative)) {
            return false;
        }
        String ext = extensionOf(file.getFileName().toString());
        return isAllowedExtension(ext, policy);
    }

    public static boolean isAllowedExtension(String extension, ChunkPolicyType chunkPolicyType) {
        if (extension == null || extension.isBlank()) {
            return false;
        }
        String ext = extension.toLowerCase(Locale.ROOT);
        return switch (chunkPolicyType) {
            case RULE_HEADING -> "md".equals(ext);
            case MANUAL_PDF_STRUCTURE -> "pdf".equals(ext);
            case GENERIC_TOKEN -> CorpusFileStoreConstants.GENERIC_TOKEN_EXTENSIONS.contains(ext);
        };
    }

    public static boolean isHiddenOrTempRelativePath(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return true;
        }
        String normalized = relativePath.replace('\\', '/');
        String fileName = Path.of(normalized).getFileName().toString();
        if (fileName.startsWith("~$")) {
            return true;
        }
        for (String segment : normalized.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            if (segment.charAt(0) == '.') {
                return true;
            }
        }
        return false;
    }

    static Path normalizeCorpusRoot(Path corpusDir) {
        if (corpusDir == null) {
            throw new VastCortexBadRequestException("corpus directory is required");
        }
        return corpusDir.toAbsolutePath().normalize();
    }

    static Path resolveUnderRoot(Path knowledgeRoot, String directoryName) {
        if (directoryName == null || directoryName.isBlank()) {
            throw new VastCortexBadRequestException("directory name is required");
        }
        if (directoryName.contains("..") || directoryName.contains("/") || directoryName.contains("\\")) {
            throw new VastCortexBadRequestException("invalid directory name: " + directoryName);
        }
        Path resolved = knowledgeRoot.resolve(directoryName).normalize();
        if (!resolved.startsWith(knowledgeRoot)) {
            throw new VastCortexBadRequestException("directory escapes knowledge root: " + directoryName);
        }
        return resolved;
    }

    private static Path resolveImportTarget(Path corpusDir, String relativePath) {
        Path normalizedRoot = normalizeCorpusRoot(corpusDir);
        String normalized = normalizeRelativePath(relativePath);
        if (normalized.isBlank() || normalized.contains("..") || normalized.startsWith("/")) {
            throw new VastCortexBadRequestException("invalid import path: " + relativePath);
        }
        Path target = normalizedRoot.resolve(normalized).normalize();
        if (!target.startsWith(normalizedRoot)) {
            throw new VastCortexBadRequestException("import path escapes corpus directory: " + relativePath);
        }
        return target;
    }

    /** 折叠连续斜杠与 {@code .} 段，与磁盘 scan 的 relativize 结果一致。 */
    static String normalizeRelativePath(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return "";
        }
        String withSlash = relativePath.replace('\\', '/');
        while (withSlash.startsWith("./")) {
            withSlash = withSlash.substring(2);
        }
        return Path.of(withSlash).normalize().toString().replace('\\', '/');
    }

    private static String sanitizeFileName(String originalFileName) {
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new VastCortexBadRequestException("file name is required");
        }
        String name = Path.of(originalFileName).getFileName().toString();
        if (name.isBlank() || name.contains("..") || name.contains("/") || name.contains("\\")) {
            throw new VastCortexBadRequestException("invalid file name: " + originalFileName);
        }
        return name;
    }

    private static String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static void validateFileSize(long contentLength) {
        if (contentLength < 0) {
            return;
        }
        if (contentLength > CorpusFileStoreConstants.IMPORT_MAX_FILE_SIZE_BYTES) {
            throw new VastCortexBadRequestException(
                    "file exceeds max size " + CorpusFileStoreConstants.IMPORT_MAX_FILE_SIZE_BYTES + " bytes");
        }
    }

    private static void validateTotalSize(long totalBytes) {
        if (totalBytes > CorpusFileStoreConstants.IMPORT_MAX_TOTAL_BYTES) {
            throw new VastCortexBadRequestException(
                    "import total exceeds max size " + CorpusFileStoreConstants.IMPORT_MAX_TOTAL_BYTES + " bytes");
        }
    }
}
