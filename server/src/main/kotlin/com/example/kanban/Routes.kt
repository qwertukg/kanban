package com.example.kanban

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put

@kotlinx.serialization.Serializable
data class CreateBoardRequest(val name: String, val repositoryPath: String, val targetBranch: String)

@kotlinx.serialization.Serializable
data class CreateColumnRequest(val name: String, val agentId: String? = null)

@kotlinx.serialization.Serializable
data class AssignAgentRequest(val agentId: String?)

@kotlinx.serialization.Serializable
data class CreateAgentRequest(val name: String, val roleInstructions: String = "", val acceptanceCriteria: String = "")

@kotlinx.serialization.Serializable
data class UpdateAgentRequest(val roleInstructions: String? = null, val acceptanceCriteria: String? = null)

@kotlinx.serialization.Serializable
data class GlobalInstructionsRequest(val instructions: String)

@kotlinx.serialization.Serializable
data class CreateTaskRequest(val title: String, val description: String? = null)

@kotlinx.serialization.Serializable
data class MessageRequest(val author: String = "agent", val message: String)

@kotlinx.serialization.Serializable
data class MoveRequest(val targetColumnId: String)

fun Route.kanbanRoutes(service: KanbanService) {
    post("/boards") {
        val request = call.receive<CreateBoardRequest>()
        val board = service.createBoard(request.name, request.repositoryPath, request.targetBranch)
        call.respond(HttpStatusCode.Created, board)
    }

    get("/boards") {
        call.respond(service.listBoards())
    }

    post("/boards/{boardId}/columns") {
        val boardId = call.parameters["boardId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val request = call.receive<CreateColumnRequest>()
        val board = service.addColumn(boardId, request.name, request.agentId)
        call.respond(board)
    }

    patch("/boards/{boardId}/columns/{columnId}/agent") {
        val boardId = call.parameters["boardId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
        val columnId = call.parameters["columnId"] ?: return@patch call.respond(HttpStatusCode.BadRequest)
        val request = call.receive<AssignAgentRequest>()
        val board = service.setColumnAgent(boardId, columnId, request.agentId)
        call.respond(board)
    }

    post("/agents") {
        val request = call.receive<CreateAgentRequest>()
        val agent = service.createAgent(request.name, request.roleInstructions, request.acceptanceCriteria)
        call.respond(HttpStatusCode.Created, agent)
    }

    get("/agents") {
        call.respond(service.listAgents())
    }

    put("/agents/{agentId}") {
        val agentId = call.parameters["agentId"] ?: return@put call.respond(HttpStatusCode.BadRequest)
        val request = call.receive<UpdateAgentRequest>()
        val agent = service.updateAgent(agentId, request.roleInstructions, request.acceptanceCriteria)
        call.respond(agent)
    }

    put("/agents/instructions/global") {
        val request = call.receive<GlobalInstructionsRequest>()
        val text = service.setGlobalInstructions(request.instructions)
        call.respond(mapOf("instructions" to text))
    }

    post("/boards/{boardId}/tasks") {
        val boardId = call.parameters["boardId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val request = call.receive<CreateTaskRequest>()
        val task = service.createTask(boardId, request.title, request.description)
        call.respond(HttpStatusCode.Created, task)
    }

    get("/boards/{boardId}/tasks") {
        val boardId = call.parameters["boardId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respond(service.listTasks(boardId))
    }

    get("/boards/{boardId}/tasks/{taskId}") {
        val boardId = call.parameters["boardId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val taskId = call.parameters["taskId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        call.respond(service.getTask(boardId, taskId))
    }

    post("/boards/{boardId}/tasks/{taskId}/messages") {
        val boardId = call.parameters["boardId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val taskId = call.parameters["taskId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val request = call.receive<MessageRequest>()
        val task = service.addMessage(boardId, taskId, request.author, request.message)
        call.respond(task)
    }

    post("/boards/{boardId}/tasks/{taskId}/move") {
        val boardId = call.parameters["boardId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val taskId = call.parameters["taskId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
        val request = call.receive<MoveRequest>()
        val task = service.moveTask(boardId, taskId, request.targetColumnId)
        call.respond(task)
    }
}
