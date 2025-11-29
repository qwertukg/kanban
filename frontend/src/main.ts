import fetch from "node-fetch";

const api = "http://localhost:8080";

async function createDemoBoard() {
  const board = await post(`${api}/boards`, {
    name: "Разработка",
    repositoryPath: "./example-repo",
    targetBranch: "main",
  });
  console.log("Создана доска", board.name, board.id);
  return board;
}

async function createAgents() {
  const roles = [
    { name: "Аналитик", roleInstructions: "Собирай требования", acceptanceCriteria: "Есть user-story" },
    { name: "Разработчик", roleInstructions: "Пиши код", acceptanceCriteria: "Зеленые тесты" },
    { name: "Тестировщик", roleInstructions: "Ищи баги", acceptanceCriteria: "Нет регрессий" },
    { name: "ДевОпс", roleInstructions: "Деплой", acceptanceCriteria: "Есть мониторинг" }
  ];
  const created = [] as any[];
  for (const role of roles) {
    created.push(await post(`${api}/agents`, role));
  }
  console.log("Созданы агенты", created.map(a => a.name).join(", "));
  return created;
}

async function addColumns(boardId: string, agents: any[]) {
  const columns = ["Анализ", "Разработка", "Тестирование", "Эксплуатация"];
  for (let i = 0; i < columns.length; i++) {
    const column = await post(`${api}/boards/${boardId}/columns`, {
      name: columns[i],
      agentId: agents[i]?.id,
    });
    console.log(`Добавлена колонка ${column.columns[column.columns.length - 2].name}`);
  }
}

async function createTask(boardId: string) {
  const task = await post(`${api}/boards/${boardId}/tasks`, {
    title: "Починить авторизацию",
    description: "Сбои OAuth",
  });
  console.log("Создана задача", task.id, "ветка", task.featureBranch);
  return task;
}

async function post(url: string, body: unknown) {
  const response = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!response.ok) {
    throw new Error(`Request failed: ${response.status} ${await response.text()}`);
  }
  return response.json();
}

async function run() {
  const board = await createDemoBoard();
  const agents = await createAgents();
  await addColumns(board.id, agents);
  await createTask(board.id);
}

run().catch((error) => {
  console.error("Ошибка сценария", error.message);
});
