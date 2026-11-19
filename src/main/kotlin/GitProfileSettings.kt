package io.github.grigala

import com.intellij.openapi.components.*
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.annotations.Tag
import com.intellij.util.xmlb.annotations.XCollection
import java.util.*

@Tag("profile")
class GitProfile(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "",
    var content: String = "",
) {
    fun copy() = GitProfile(id, name, content)
    override fun toString() = name.ifBlank { MessageBundle.message("profile.unnamed") }
    override fun equals(other: Any?) = other is GitProfile && id == other.id && name == other.name && content == other.content
    override fun hashCode() = id.hashCode()

    companion object {
        val TEMPLATE = """
            |[user]
            |	name = Your Name
            |	email = you@example.com
            |	signingkey = ABCDEF0123456789
            |[commit]
            |	gpgsign = true
            |[tag]
            |	gpgsign = true
            |
            |# SSH signing instead of GPG:
            |# [gpg]
            |#	format = ssh
            |# [user]
            |#	signingkey = ~/.ssh/id_ed25519_work.pub
            |
            |# Dedicated SSH key for this account (useful for several GitHub accounts):
            |# [core]
            |#	sshCommand = ssh -i ~/.ssh/id_ed25519_work -o IdentitiesOnly=yes
            |""".trimMargin()
    }
}

@Service(Service.Level.APP)
@State(name = "GitConfigDoneRightProfiles", storages = [Storage("gitConfigDoneRight.xml")])
class GitProfilesSettings : PersistentStateComponent<GitProfilesSettings.State> {
    class State {
        @XCollection(style = XCollection.Style.v2)
        var profiles: MutableList<GitProfile> = mutableListOf()
    }

    private var state = State()

    override fun getState() = state
    override fun loadState(state: State) {
        this.state = state
    }

    var profiles: List<GitProfile>
        get() = state.profiles.map { it.copy() }
        set(value) {
            state.profiles = value.map { it.copy() }.toMutableList()
        }

    fun find(id: String?): GitProfile? = id?.let { state.profiles.firstOrNull { p -> p.id == it }?.copy() }

    companion object {
        fun getInstance(): GitProfilesSettings = service()
    }
}

/** The profile selected for one project. Stored in workspace.xml.
 *  e.g.
 *   <component name="GitConfigDoneRightProject">
 *     <option name="profileId" value="8acdd7c6-5eb7-43e4-9d95-5fca8ce6c016" />
 *   </component>
 * */
@Service(Service.Level.PROJECT)
@State(name = "GitConfigDoneRightProject", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class ProjectGitProfileSettings : PersistentStateComponent<ProjectGitProfileSettings.State> {
    class State {
        var profileId: String? = null
    }

    private var state = State()

    override fun getState() = state
    override fun loadState(state: State) {
        this.state = state
    }

    var profileId: String?
        get() = state.profileId
        set(value) {
            state.profileId = value
        }

    val profile: GitProfile? get() = GitProfilesSettings.getInstance().find(profileId)

    companion object {
        fun getInstance(project: Project): ProjectGitProfileSettings = project.service()
    }
}
