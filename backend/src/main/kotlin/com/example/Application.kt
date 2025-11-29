package com.example

import io.ktor.server.application.*
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.request.*
import io.ktor.server.routing.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.plugins.cors.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.UUID

fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0") {
        install(ContentNegotiation) {
            json(Json {
                prettyPrint = true
                ignoreUnknownKeys = true
            })
        }
        install(CORS) {
            anyHost()
            allowHeader(HttpHeaders.ContentType)
        }
        routing {
            get("/health") {
                call.respond(mapOf("status" to "ok"))
            }

            agentRoutes()
            boardRoutes()
            globalInstructionRoutes()
        }
    }.start(wait = true)
}

// ---- Data layer ----
@Serializable
data class Agent(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val roleInstructions: String = "",
    val acceptanceCriteria: String = "",
    val busy: Boolean = false,
)

@Serializable
data class Board(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val targetBranch: String = "main",
    val columns: MutableList<Column> = mutableListOf(),
    val tasks: MutableList<Task> = mutableListOf(),
)

@Serializable
data class Column(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val agentId: String? = null,
    val builtIn: Boolean = false,
)

@Serializable
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val branchName: String,
    val targetBranch: String,
    var columnId: String,
    val chat: MutableList<ChatMessage> = mutableListOf(),
    var merged: Boolean = false,
)

@Serializable
data class ChatMessage(
    val author: String,
    val content: String,
    val createdAt: Long = Instant.now().toEpochMilli(),
)

object InMemoryStore {
    val agents = mutableListOf<Agent>()
    val boards = mutableListOf<Board>()
    var globalInstructions: String = ""
}

// ---- Request DTOs ----
@Serializable
data class CreateBoardRequest(val name: String, val targetBranch: String = "main")

@Serializable
data class CreateColumnRequest(val name: String, val agentId: String? = null)

@Serializable
data class CreateAgentRequest(val name: String, val roleInstructions: String = "", val acceptanceCriteria: String = "")

@Serializable
data class GlobalInstructionsRequest(val content: String)

@Serializable
data class CreateTaskRequest(val title: String, val description: String = "", val targetBranch: String = "main")

@Serializable
data class MoveTaskRequest(val columnId: String)

@Serializable
data class ChatMessageRequest(val author: String, val content: String)

// ---- Routing ----
fun Route.agentRoutes() {
    route("/agents") {
        get {
            call.respond(InMemoryStore.agents)
        }
        post {
            val body = call.receive<CreateAgentRequest>()
            val agent = Agent(
                name = body.name,
                roleInstructions = body.roleInstructions,
                acceptanceCriteria = body.acceptanceCriteria,
            )
            InMemoryStore.agents += agent
            call.respond(HttpStatusCode.Created, agent)
        }
    }
}

fun Route.boardRoutes() {
    route("/boards") {
        get {
            call.respond(InMemoryStore.boards)
        }
        post {
            val body = call.receive<CreateBoardRequest>()
            val openColumn = Column(name = "Open", builtIn = true)
            val closedColumn = Column(name = "Closed", builtIn = true)
            val board = Board(
                name = body.name,
                targetBranch = body.targetBranch,
                columns = mutableListOf(openColumn, closedColumn),
            )
            InMemoryStore.boards += board
            call.respond(HttpStatusCode.Created, board)
        }
        route("/{boardId}") {
            get {
                val board = findBoard(call) ?: return@get
                call.respond(board)
            }
            route("/columns") {
                get {
                    val board = findBoard(call) ?: return@get
                    call.respond(board.columns)
                }
                post {
                    val board = findBoard(call) ?: return@post
                    val body = call.receive<CreateColumnRequest>()
                    val column = Column(name = body.name, agentId = body.agentId)
                    board.columns.add(board.columns.size - 1, column)
                    call.respond(HttpStatusCode.Created, column)
                }
            }
            route("/tasks") {
                get {
                    val board = findBoard(call) ?: return@get
                    call.respond(board.tasks)
                }
                post {
                    val board = findBoard(call) ?: return@post
                    val body = call.receive<CreateTaskRequest>()
                    val openColumn = board.columns.first { it.name == "Open" }
                    val branchName = generateBranchName(body.title, body.targetBranch)
                    val task = Task(
                        title = body.title,
                        description = body.description,
                        branchName = branchName,
                        targetBranch = body.targetBranch,
                        columnId = openColumn.id,
                    )
                    task.chat.add(
                        ChatMessage(
                            author = "system",
                            content = "Feature branch '$branchName' created from ${task.targetBranch}.",
                        )
                    )
                    board.tasks += task
                    call.respond(HttpStatusCode.Created, task)
                }
            }
            route("/tasks/{taskId}") {
                get {
                    val task = findTask(call) ?: return@get
                    call.respond(task)
                }
                post("/move") {
                    val board = findBoard(call) ?: return@post
                    val task = findTask(call) ?: return@post
                    val body = call.receive<MoveTaskRequest>()
                    val targetColumn = board.columns.find { it.id == body.columnId }
                    if (targetColumn == null) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("message" to "Column not found"))
                        return@post
                    }
                    val previousColumn = board.columns.find { it.id == task.columnId }
                    task.columnId = targetColumn.id

                    targetColumn.agentId?.let { agentId ->
                        val agent = InMemoryStore.agents.find { it.id == agentId }
                        if (agent != null) {
                            val message = buildString {
                                append("${agent.name} picked up the task for ${targetColumn.name} stage. ")
                                if (agent.roleInstructions.isNotBlank()) append("Role: ${agent.roleInstructions}. ")
                                if (agent.acceptanceCriteria.isNotBlank()) append("Acceptance: ${agent.acceptanceCriteria}.")
                            }
                            task.chat.add(ChatMessage(author = agent.name, content = message))
                        }
                    }

                    if (targetColumn.name == "Closed") {
                        task.merged = true
                        task.chat.add(
                            ChatMessage(
                                author = "system",
                                content = "Feature branch '${task.branchName}' merged into ${task.targetBranch}.",
                            )
                        )
                    } else if (previousColumn != null && previousColumn.name != targetColumn.name) {
                        task.chat.add(
                            ChatMessage(
                                author = "system",
                                content = "Task moved from ${previousColumn.name} to ${targetColumn.name}.",
                            )
                        )
                    }

                    call.respond(task)
                }
                route("/messages") {
                    get {
                        val task = findTask(call) ?: return@get
                        call.respond(task.chat)
                    }
                    post {
                        val task = findTask(call) ?: return@post
                        val body = call.receive<ChatMessageRequest>()
                        task.chat.add(ChatMessage(author = body.author, content = body.content))
                        call.respond(HttpStatusCode.Created, task.chat.last())
                    }
                }
            }
        }
    }
}

fun Route.globalInstructionRoutes() {
    route("/global-instructions") {
        get {
            call.respond(mapOf("content" to InMemoryStore.globalInstructions))
        }
        put {
            val body = call.receive<GlobalInstructionsRequest>()
            InMemoryStore.globalInstructions = body.content
            call.respond(mapOf("content" to InMemoryStore.globalInstructions))
        }
    }
}

// ---- Helpers ----
fun findBoard(call: ApplicationCall): Board? {
    val boardId = call.parameters["boardId"]
    val board = InMemoryStore.boards.find { it.id == boardId }
    if (board == null) {
        call.respond(HttpStatusCode.NotFound, mapOf("message" to "Board not found"))
    }
    return board
}

fun findTask(call: ApplicationCall): Task? {
    val board = findBoard(call) ?: return null
    val taskId = call.parameters["taskId"]
    val task = board.tasks.find { it.id == taskId }
    if (task == null) {
        call.respond(HttpStatusCode.NotFound, mapOf("message" to "Task not found"))
    }
    return task
}

fun generateBranchName(title: String, targetBranch: String): String {
    val sanitized = title.lowercase().replace("[^a-z0-9]+".toRegex(), "-").trim('-')
    val suffix = UUID.randomUUID().toString().take(8)
    return "$targetBranch-$sanitized-$suffix"
}
