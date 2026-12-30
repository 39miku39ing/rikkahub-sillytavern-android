package me.rerere.rikkahub.data.skills

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

// 公共目录可由其他应用改写。只发现说明文档，不注册触发器、命令或 MCP 服务。
internal fun listPublicSkills(root: File?): List<SkillMetadata> {
    if (root == null) return emptyList()
    val dirs = try {
        if (!root.isDirectory || !root.canRead() || Files.isSymbolicLink(root.toPath())) return emptyList()
        root.listFiles().orEmpty()
    } catch (_: SecurityException) {
        return emptyList()
    }
    return dirs.filterNot { it.name.startsWith('.') }.mapNotNull { dir ->
        val (key, content) = readPublicDocument(dir) ?: return@mapNotNull null
        val fields = SkillFrontmatterParser.parse(content)
        SkillMetadata(
            name = fields["name"]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
            description = fields["description"]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null,
            skillDir = dir,
            publicKey = key,
        )
    }.sortedWith(compareBy({ it.name }, { it.skillDir.name }))
}

internal fun SkillMetadata.readContent(): String? {
    if (publicKey == null) return skillFile.takeIf { it.isFile }?.readText()
    return readPublicDocument(skillDir)?.takeIf { it.first == publicKey }?.second
}

private fun readPublicDocument(dir: File): Pair<String, String>? {
    return try {
        val file = dir.resolve("SKILL.md")
        if (dir.parentFile?.let { Files.isSymbolicLink(it.toPath()) } == true ||
            !dir.isDirectory || Files.isSymbolicLink(dir.toPath()) ||
            !file.isFile || Files.isSymbolicLink(file.toPath()) || !file.canRead()
        ) return null
        val length = file.length().takeIf { it in 1L..1_048_576L } ?: return null
        val bytes = ByteArray(length.toInt())
        DataInputStream(file.inputStream()).use { input ->
            input.readFully(bytes)
            if (input.read() != -1) return null
        }
        // 用户只授权此目录中的这份文档；同名替换或修改后必须重新启用。
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        "public:${dir.name}:${java.util.Base64.getEncoder().encodeToString(digest)}" to
            bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

// Files.walk 默认不跟随符号链接，避免递归删除公共目录外的内容。
internal fun deletePublicSkillDir(dir: File): Boolean = try {
    Files.walk(dir.toPath()).use { paths ->
        paths.sorted(Comparator.reverseOrder()).forEach { Files.delete(it) }
    }
    true
} catch (_: IOException) {
    false
} catch (_: java.io.UncheckedIOException) {
    false
} catch (_: SecurityException) {
    false
}
