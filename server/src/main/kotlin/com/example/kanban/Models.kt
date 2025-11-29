package com.example.kanban

import kotlinx.serialization.Serializable

@Serializable
data class Agent(
    val id: String,
    val name: String,
    val roleInstructions: String = "",
    val acceptanceCriteria: String = "",
    val isBusy: Boolean = false
)

@Serializable
data class Column(
    val id: String,
    val name: String,
    val order: Int,
    val agentId: String? = null
)

@Serializable
data class Board(
    val id: String,
    val name: String,
    val targetBranch: String,
    val repositoryPath: String,
    val columns: List<Column>,
    val globalAgentInstructions: String = ""
)

@Serializable
data class ChatMessage(
    val id: String,
    val taskId: String,
    val author: String,
    val message: String,
    val timestamp: Long
)

@Serializable
data class Task(
    val id: String,
    val boardId: String,
    val title: String,
    val description: String? = null,
    val columnId: String,
    val featureBranch: String? = null,
    val messages: List<ChatMessage> = emptyList()
)

@Serializable
data class GitOperationResult(
    val success: Boolean,
    val message: String
)
