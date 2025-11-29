package com.example.kanban

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class KanbanService(private val gitService: GitService) {
    private val mutex = Mutex()
    private val boards = mutableMapOf<String, Board>()
    private val agents = mutableMapOf<String, Agent>()
    private val tasks = mutableMapOf<String, MutableList<Task>>()
    private var globalInstructions: String = ""

    suspend fun createBoard(name: String, repositoryPath: String, targetBranch: String): Board = mutex.withLock {
        val boardId = UUID.randomUUID().toString()
        val open = Column(id = UUID.randomUUID().toString(), name = OPEN_COLUMN, order = 0)
        val closed = Column(id = UUID.randomUUID().toString(), name = CLOSED_COLUMN, order = 10_000)
        val board = Board(
            id = boardId,
            name = name,
            targetBranch = targetBranch,
            repositoryPath = repositoryPath,
            columns = listOf(open, closed),
            globalAgentInstructions = globalInstructions
        )
        boards[boardId] = board
        tasks[boardId] = mutableListOf()
        board
    }

    suspend fun addColumn(boardId: String, name: String, agentId: String?): Board = mutex.withLock {
        val board = boards[boardId] ?: error("Board not found")
        require(name != OPEN_COLUMN && name != CLOSED_COLUMN) { "Reserved column name" }
        val closed = board.columns.first { it.name == CLOSED_COLUMN }
        val nextOrder = board.columns.filter { it.name != CLOSED_COLUMN }.maxOfOrNull { it.order }?.plus(10) ?: 10
        val column = Column(id = UUID.randomUUID().toString(), name = name, order = nextOrder, agentId = agentId)
        val updatedColumns = (board.columns.filter { it.name != CLOSED_COLUMN } + column + closed)
            .sortedBy { it.order }
        val updatedBoard = board.copy(columns = updatedColumns)
        boards[boardId] = updatedBoard
        updatedBoard
    }

    suspend fun setColumnAgent(boardId: String, columnId: String, agentId: String?): Board = mutex.withLock {
        val board = boards[boardId] ?: error("Board not found")
        val updatedColumns = board.columns.map { column ->
            if (column.id == columnId) column.copy(agentId = agentId) else column
        }
        val updatedBoard = board.copy(columns = updatedColumns)
        boards[boardId] = updatedBoard
        updatedBoard
    }

    suspend fun createAgent(name: String, roleInstructions: String, acceptanceCriteria: String): Agent = mutex.withLock {
        val id = UUID.randomUUID().toString()
        val agent = Agent(id = id, name = name, roleInstructions = roleInstructions, acceptanceCriteria = acceptanceCriteria)
        agents[id] = agent
        agent
    }

    suspend fun updateAgent(agentId: String, roleInstructions: String?, acceptanceCriteria: String?): Agent = mutex.withLock {
        val agent = agents[agentId] ?: error("Agent not found")
        val updated = agent.copy(
            roleInstructions = roleInstructions ?: agent.roleInstructions,
            acceptanceCriteria = acceptanceCriteria ?: agent.acceptanceCriteria
        )
        agents[agentId] = updated
        updated
    }

    suspend fun setGlobalInstructions(instructions: String): String = mutex.withLock {
        globalInstructions = instructions
        boards.replaceAll { _, board -> board.copy(globalAgentInstructions = instructions) }
        instructions
    }

    suspend fun listBoards(): List<Board> = mutex.withLock { boards.values.toList() }

    suspend fun listAgents(): List<Agent> = mutex.withLock { agents.values.toList() }

    suspend fun createTask(boardId: String, title: String, description: String?): Task = mutex.withLock {
        val board = boards[boardId] ?: error("Board not found")
        val openColumn = board.columns.first { it.name == OPEN_COLUMN }
        val taskId = UUID.randomUUID().toString()
        val featureBranch = "feature/$taskId"
        val gitResult = gitService.createFeatureBranch(board.repositoryPath, board.targetBranch, featureBranch)
        val message = ChatMessage(
            id = UUID.randomUUID().toString(),
            taskId = taskId,
            author = "system",
            message = gitResult.message,
            timestamp = System.currentTimeMillis()
        )
        val task = Task(
            id = taskId,
            boardId = boardId,
            title = title,
            description = description,
            columnId = openColumn.id,
            featureBranch = featureBranch,
            messages = listOf(message)
        )
        tasks.getValue(boardId).add(task)
        task
    }

    suspend fun addMessage(boardId: String, taskId: String, author: String, message: String): Task = mutex.withLock {
        val existing = findTaskInternal(boardId, taskId)
        val chatMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            taskId = taskId,
            author = author,
            message = message,
            timestamp = System.currentTimeMillis()
        )
        val updated = existing.copy(messages = existing.messages + chatMessage)
        replaceTask(boardId, updated)
        updated
    }

    suspend fun moveTask(boardId: String, taskId: String, targetColumnId: String): Task = mutex.withLock {
        val board = boards[boardId] ?: error("Board not found")
        val existing = findTaskInternal(boardId, taskId)
        val targetColumn = board.columns.firstOrNull { it.id == targetColumnId }
            ?: error("Column not found")
        var messages = existing.messages
        if (targetColumn.name == CLOSED_COLUMN && existing.featureBranch != null) {
            val gitResult = gitService.mergeFeatureBranch(board.repositoryPath, board.targetBranch, existing.featureBranch)
            messages = messages + ChatMessage(
                id = UUID.randomUUID().toString(),
                taskId = taskId,
                author = "system",
                message = "Merge result: ${gitResult.message}",
                timestamp = System.currentTimeMillis()
            )
        }
        val updated = existing.copy(columnId = targetColumnId, messages = messages)
        replaceTask(boardId, updated)
        updated
    }

    suspend fun listTasks(boardId: String): List<Task> = mutex.withLock { tasks[boardId]?.toList() ?: error("Board not found") }

    suspend fun getTask(boardId: String, taskId: String): Task = mutex.withLock { findTaskInternal(boardId, taskId) }

    private fun findTaskInternal(boardId: String, taskId: String): Task {
        val boardTasks = tasks[boardId] ?: error("Board not found")
        return boardTasks.firstOrNull { it.id == taskId } ?: error("Task not found")
    }

    private fun replaceTask(boardId: String, task: Task) {
        val boardTasks = tasks[boardId] ?: error("Board not found")
        val index = boardTasks.indexOfFirst { it.id == task.id }
        if (index == -1) error("Task not found")
        boardTasks[index] = task
    }

    companion object {
        const val OPEN_COLUMN = "Open"
        const val CLOSED_COLUMN = "Closed"
    }
}
