package io.github.grigala

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.wm.WindowManager
import git4idea.commands.Git
import git4idea.commands.GitCommand
import git4idea.commands.GitLineHandler
import git4idea.repo.GitRepository
import git4idea.repo.GitRepositoryChangeListener
import git4idea.repo.GitRepositoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

@Service(Service.Level.PROJECT)
class GitProfileApplier(private val project: Project, private val cs: CoroutineScope) {
    private val mutex = Mutex()

    private val applied = ConcurrentHashMap<String, String>()

    fun select(profile: GitProfile?) {
        ProjectGitProfileSettings.getInstance(project).profileId = profile?.id
        applyAsync()
    }

    /** Applies the selected profile to every repository of the project. */
    fun applyAsync() = launchApply(null)

    fun applyIfNeeded(repo: GitRepository) {
        val include = ProjectGitProfileSettings.getInstance(project).profile
            ?.let { GitProfileFiles.gitPath(GitProfileFiles.DEFAULT.fileFor(it)) }
        if (applied[repo.root.path] != include.orEmpty()) launchApply(listOf(repo))
    }

    private fun launchApply(repositories: List<GitRepository>?) {
        cs.launch {
            mutex.withLock {
                withContext(Dispatchers.IO) { apply(repositories ?: GitRepositoryManager.getInstance(project).repositories) }
            }
            withContext(Dispatchers.Main) {
                WindowManager.getInstance().getStatusBar(project)?.updateWidget(GitProfileStatusBarWidgetFactory.ID)
            }
        }
    }

    private fun apply(repositories: List<GitRepository>) {
        val profile = ProjectGitProfileSettings.getInstance(project).profile
        val include = profile?.let { GitProfileFiles.gitPath(GitProfileFiles.DEFAULT.write(it)) }
        val failures = repositories.mapNotNull { repo ->
            runCatching { applyTo(repo, include) }
                .onSuccess { applied[repo.root.path] = include.orEmpty() }
                .onFailure { applied.remove(repo.root.path) }
                .exceptionOrNull()?.let { repo to it }
        }
        if (failures.isNotEmpty()) {
            failures.forEach { (repo, e) -> thisLogger().warn("Failed to apply git profile to ${repo.root}", e) }
            NotificationGroupManager.getInstance().getNotificationGroup("GitConfigDoneRight")
                .createNotification(
                    MessageBundle.message("notification.apply.failed.title"),
                    failures.joinToString("<br/>") { (repo, e) -> "${repo.root.presentableUrl}: ${e.message}" },
                    NotificationType.ERROR,
                )
                .notify(project)
        }
    }

    private fun applyTo(repo: GitRepository, include: String?) {
        ProfileIncludeUpdater(GitProfileFiles.DEFAULT) { args, ok -> git(repo, args, ok) }.update(include)
    }

    private fun git(repo: GitRepository, params: List<String>, okExitCodes: Set<Int>): List<String> {
        val handler = GitLineHandler(project, repo.root, GitCommand.CONFIG).apply {
            setSilent(true)
            addParameters(params)
        }
        val result = Git.getInstance().runCommand(handler)
        if (result.exitCode !in okExitCodes) {
            error(result.errorOutputAsJoinedString.ifBlank { "git config ${params.joinToString(" ")} exited with ${result.exitCode}" })
        }
        return result.output
    }

    companion object {
        fun getInstance(project: Project): GitProfileApplier = project.service()

        /** Called after profiles were edited in the settings: refresh files and all open projects. */
        fun profilesChanged() {
            GitProfileFiles.DEFAULT.sync(GitProfilesSettings.getInstance().profiles)
            ProjectManager.getInstance().openProjects.forEach { getInstance(it).applyAsync() }
        }
    }
}

/**
 * Applies the profile to repositories as they are detected (project open, new clone, new VCS root...).
 *
 * Git4Idea publishes this event when a repository is registered and on every later state change;
 */
class GitProfileRepositoryListener(private val project: Project) : GitRepositoryChangeListener {
    override fun repositoryChanged(repository: GitRepository) {
        GitProfileApplier.getInstance(project).applyIfNeeded(repository)
    }
}
