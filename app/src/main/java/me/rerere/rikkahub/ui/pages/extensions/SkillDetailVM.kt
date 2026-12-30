package me.rerere.rikkahub.ui.pages.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import me.rerere.rikkahub.utils.l10n
import me.rerere.rikkahub.data.skills.SkillFrontmatterParser
import me.rerere.rikkahub.data.skills.SkillManager
import me.rerere.rikkahub.data.skills.SkillMetadata
import me.rerere.rikkahub.data.skills.SkillPaths
import me.rerere.rikkahub.data.skills.readContent

data class SkillFile(
    val relativePath: String,
    val size: Long,
) {
    val name: String get() = relativePath.substringAfterLast('/')
}

sealed class SkillFileNode {
    data class FileNode(val skillFile: SkillFile) : SkillFileNode()
    data class DirNode(
        val name: String,
        val relativePath: String,
        val children: List<SkillFileNode>,
    ) : SkillFileNode()
}

class SkillDetailVM(
    private val skillManager: SkillManager,
) : ViewModel() {

    private val _tree = MutableStateFlow<List<SkillFileNode>>(emptyList())
    val tree = _tree.asStateFlow()

    private val _updating = MutableStateFlow(false)
    val updating = _updating.asStateFlow()

    private val _hasUpdateSource = MutableStateFlow(false)
    val hasUpdateSource = _hasUpdateSource.asStateFlow()

    private val _readOnly = MutableStateFlow(true)
    val readOnly = _readOnly.asStateFlow()

    private val _publicDocument = MutableStateFlow<String?>(null)
    val publicDocument = _publicDocument.asStateFlow()

    private var skillName = ""
    private val _currentSkill = MutableStateFlow<SkillMetadata?>(null)
    val currentSkill = _currentSkill.asStateFlow()

    fun init(name: String) {
        if (skillName == name) return
        skillName = name
        _currentSkill.value = null
        _readOnly.value = true
        _publicDocument.value = null
        _tree.value = emptyList()
        _hasUpdateSource.value = false
        loadFiles()
    }

    fun loadFiles() {
        val name = skillName
        viewModelScope.launch(Dispatchers.IO) {
            val skill = skillManager.findSkill(name)
            if (name != skillName) return@launch
            _currentSkill.value = skill
            if (skill == null) return@launch
            _readOnly.value = skill.builtin || skill.publicKey != null
            _publicDocument.value = if (skill.publicKey != null) skill.readContent().orEmpty() else null
            if (skill.publicKey != null) {
                _tree.value = emptyList()
                _hasUpdateSource.value = false
                return@launch
            }
            val files = skill.skillDir.walkTopDown()
                .filter { it.isFile }
                .map { SkillFile(it.relativeTo(skill.skillDir).invariantSeparatorsPath, it.length()) }
                .toList()
            _tree.value = buildTree(files, prefix = "")
            // 检查是否有 GitHub 更新源
            _hasUpdateSource.value = skill.skillDir.resolve(".rikkahub_source.json").exists()
        }
    }

    fun refreshSourceStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = skillManager.findSkill(skillName)?.takeIf { it.publicKey == null }?.skillDir ?: return@launch
            _hasUpdateSource.value = dir.resolve(".rikkahub_source.json").exists()
        }
    }

    private fun buildTree(files: List<SkillFile>, prefix: String): List<SkillFileNode> {
        val (direct, nested) = files.partition { !it.relativePath.removePrefix(prefix).contains('/') }
        val dirs = nested
            .groupBy { it.relativePath.removePrefix(prefix).substringBefore('/') }
            .toSortedMap()
            .map { (dirName, children) ->
                val dirPath = prefix + dirName
                SkillFileNode.DirNode(dirName, dirPath, buildTree(children, "$dirPath/"))
            }
        val fileNodes = direct
            .sortedWith(compareBy({ it.relativePath != "SKILL.md" }, { it.name }))
            .map { SkillFileNode.FileNode(it) }
        return dirs + fileNodes
    }

    fun readFile(skillFile: SkillFile): String {
        val skillDir = currentSkill.value?.takeIf { it.publicKey == null }?.skillDir ?: return ""
        return SkillPaths.resolveSkillFile(skillDir, skillFile.relativePath)
            ?.takeIf { it.exists() }
            ?.readText()
            .orEmpty()
    }

    fun setUpdating(v: Boolean) { _updating.value = v }

    // Returns null on success, error message on failure
    fun saveFile(relativePath: String, content: String, onResult: (String?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_readOnly.value) {
                withContext(Dispatchers.Main) { onResult(l10n("此技能只读", "This skill is read-only")) }
                return@launch
            }
            if (relativePath == "SKILL.md") {
                val name = SkillFrontmatterParser.parse(content)["name"]
                if (name != skillName) {
                    withContext(Dispatchers.Main) { onResult(l10n("不允许修改技能名称（name 字段必须为 \"$skillName\"）", "Skill name cannot be changed (the name field must be \"$skillName\")")) }
                    return@launch
                }
            }
            val success = skillManager.saveSkillFile(skillName, relativePath, content)
            loadFiles()
            withContext(Dispatchers.Main) { onResult(if (success) null else l10n("保存失败", "Failed to save")) }
        }
    }

    fun deleteFile(skillFile: SkillFile, onResult: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val success = !_readOnly.value && skillManager.deleteSkillFile(skillName, skillFile.relativePath)
            if (success) loadFiles()
            withContext(Dispatchers.Main) { onResult(success) }
        }
    }

    fun deleteDir(node: SkillFileNode.DirNode, onResult: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val success = !_readOnly.value && skillManager.deleteSkillDir(skillName, node.relativePath)
            if (success) loadFiles()
            withContext(Dispatchers.Main) { onResult(success) }
        }
    }
}
