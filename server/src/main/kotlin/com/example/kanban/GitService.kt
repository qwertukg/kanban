package com.example.kanban

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.lib.Ref
import java.io.File

class GitService {
    fun createFeatureBranch(repositoryPath: String, targetBranch: String, featureBranch: String): GitOperationResult {
        val result = withGit(repositoryPath) { git ->
            checkoutBranch(git, targetBranch)
            val existing: Ref? = git.repository.findRef(featureBranch)
            if (existing == null) {
                git.branchCreate().setName(featureBranch).setStartPoint(targetBranch).call()
            }
            git.checkout().setName(featureBranch).call()
            GitOperationResult(success = true, message = "Feature branch $featureBranch ready")
        }
        return result.getOrElse { error ->
            GitOperationResult(success = false, message = "Failed to create feature branch: ${error.message}")
        }
    }

    fun mergeFeatureBranch(repositoryPath: String, targetBranch: String, featureBranch: String): GitOperationResult {
        val result = withGit(repositoryPath) { git ->
            checkoutBranch(git, targetBranch)
            val mergeResult = git.merge().include(git.repository.findRef(featureBranch)).call()
            GitOperationResult(success = mergeResult.mergeStatus.isSuccessful, message = mergeResult.mergeStatus.toString())
        }
        return result.getOrElse { error ->
            GitOperationResult(success = false, message = "Failed to merge: ${error.message}")
        }
    }

    private fun checkoutBranch(git: Git, branch: String) {
        val ref = git.repository.findRef(branch)
        if (ref == null) {
            git.branchCreate().setName(branch).call()
        }
        git.checkout().setName(branch).call()
    }

    private fun <T> withGit(repositoryPath: String, block: (Git) -> T): Result<T> {
        return runCatching {
            Git.open(File(repositoryPath)).use { git ->
                block(git)
            }
        }
    }
}
