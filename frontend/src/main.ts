type Agent = {
  id: string;
  name: string;
  roleInstructions: string;
  acceptanceCriteria: string;
  busy: boolean;
};

type Column = {
  id: string;
  name: string;
  agentId?: string;
  builtIn: boolean;
};

type ChatMessage = {
  author: string;
  content: string;
  createdAt: number;
};

type Task = {
  id: string;
  title: string;
  description: string;
  branchName: string;
  targetBranch: string;
  columnId: string;
  merged: boolean;
  chat: ChatMessage[];
};

type Board = {
  id: string;
  name: string;
  targetBranch: string;
  columns: Column[];
  tasks: Task[];
};

const apiBase = 'http://localhost:8080';

const app = document.querySelector<HTMLDivElement>('#app');
if (!app) throw new Error('App root not found');

let boards: Board[] = [];
let agents: Agent[] = [];
let selectedBoardId: string | null = null;

function el<K extends keyof HTMLElementTagNameMap>(tag: K, className?: string, text?: string) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text) node.textContent = text;
  return node;
}

async function fetchJson<T>(url: string, options?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    headers: { 'Content-Type': 'application/json' },
    ...options,
  });
  if (!res.ok) throw new Error(await res.text());
  return res.json();
}

async function loadData() {
  agents = await fetchJson<Agent[]>(`${apiBase}/agents`);
  boards = await fetchJson<Board[]>(`${apiBase}/boards`);
  if (!selectedBoardId && boards.length) selectedBoardId = boards[0].id;
  render();
}

async function createAgent(form: HTMLFormElement) {
  const formData = new FormData(form);
  await fetchJson(`${apiBase}/agents`, {
    method: 'POST',
    body: JSON.stringify({
      name: formData.get('name'),
      roleInstructions: formData.get('role'),
      acceptanceCriteria: formData.get('acceptance'),
    }),
  });
  form.reset();
  await loadData();
}

async function createBoard(form: HTMLFormElement) {
  const formData = new FormData(form);
  const board = await fetchJson<Board>(`${apiBase}/boards`, {
    method: 'POST',
    body: JSON.stringify({
      name: formData.get('boardName'),
      targetBranch: formData.get('targetBranch') || 'main',
    }),
  });
  selectedBoardId = board.id;
  form.reset();
  await loadData();
}

async function createColumn(form: HTMLFormElement) {
  if (!selectedBoardId) return;
  const formData = new FormData(form);
  await fetchJson(`${apiBase}/boards/${selectedBoardId}/columns`, {
    method: 'POST',
    body: JSON.stringify({
      name: formData.get('columnName'),
      agentId: formData.get('agentId') || null,
    }),
  });
  form.reset();
  await loadData();
}

async function createTask(form: HTMLFormElement) {
  if (!selectedBoardId) return;
  const formData = new FormData(form);
  await fetchJson(`${apiBase}/boards/${selectedBoardId}/tasks`, {
    method: 'POST',
    body: JSON.stringify({
      title: formData.get('taskTitle'),
      description: formData.get('taskDescription'),
      targetBranch: formData.get('taskBranch') || 'main',
    }),
  });
  form.reset();
  await loadData();
}

async function moveTask(boardId: string, task: Task, direction: 1 | -1) {
  const board = boards.find((b) => b.id === boardId);
  if (!board) return;
  const currentIndex = board.columns.findIndex((c) => c.id === task.columnId);
  const nextIndex = currentIndex + direction;
  if (nextIndex < 0 || nextIndex >= board.columns.length) return;
  const nextColumn = board.columns[nextIndex];
  await fetchJson(`${apiBase}/boards/${boardId}/tasks/${task.id}/move`, {
    method: 'POST',
    body: JSON.stringify({ columnId: nextColumn.id }),
  });
  await loadData();
}

async function updateGlobalInstructions(textarea: HTMLTextAreaElement) {
  await fetchJson(`${apiBase}/global-instructions`, {
    method: 'PUT',
    body: JSON.stringify({ content: textarea.value }),
  });
  alert('Глобальные инструкции сохранены');
}

function renderControls(container: HTMLElement) {
  const panel = el('div', 'panel');
  const heading = el('h2', undefined, 'Настройки');
  panel.appendChild(heading);

  const boardSelect = el('div', 'form-group');
  const boardLabel = el('label', undefined, 'Выберите доску');
  const select = el('select');
  boards.forEach((b) => {
    const option = el('option');
    option.value = b.id;
    option.textContent = `${b.name} (${b.targetBranch})`;
    if (b.id === selectedBoardId) option.selected = true;
    select.appendChild(option);
  });
  select.onchange = () => {
    selectedBoardId = select.value;
    render();
  };
  boardSelect.append(boardLabel, select);
  panel.appendChild(boardSelect);

  const boardForm = el('form');
  boardForm.className = 'form-group';
  boardForm.innerHTML = `
    <label>Новая доска</label>
    <input required name="boardName" placeholder="Название" />
    <input name="targetBranch" placeholder="Целевая ветка (main)" />
    <button type="submit">Создать доску</button>
  `;
  boardForm.onsubmit = async (e) => {
    e.preventDefault();
    await createBoard(boardForm);
  };
  panel.appendChild(boardForm);

  const agentForm = el('form');
  agentForm.className = 'form-group';
  agentForm.innerHTML = `
    <label>Создать ИИ агента</label>
    <input required name="name" placeholder="Имя" />
    <textarea name="role" placeholder="Инструкции по роли"></textarea>
    <textarea name="acceptance" placeholder="Критерии приемки"></textarea>
    <button type="submit">Добавить агента</button>
  `;
  agentForm.onsubmit = async (e) => {
    e.preventDefault();
    await createAgent(agentForm);
  };
  panel.appendChild(agentForm);

  const columnForm = el('form');
  columnForm.className = 'form-group';
  columnForm.innerHTML = `
    <label>Добавить колонку</label>
    <input required name="columnName" placeholder="Название колонки" />
    <select name="agentId">
      <option value="">Без агента</option>
      ${agents.map((a) => `<option value="${a.id}">${a.name}</option>`).join('')}
    </select>
    <button type="submit">Добавить колонку</button>
  `;
  columnForm.onsubmit = async (e) => {
    e.preventDefault();
    await createColumn(columnForm);
  };
  panel.appendChild(columnForm);

  const taskForm = el('form');
  taskForm.className = 'form-group';
  taskForm.innerHTML = `
    <label>Создать задачу</label>
    <input required name="taskTitle" placeholder="Заголовок" />
    <textarea name="taskDescription" placeholder="Описание"></textarea>
    <input name="taskBranch" placeholder="Целевая ветка (main)" />
    <button type="submit">Создать задачу</button>
  `;
  taskForm.onsubmit = async (e) => {
    e.preventDefault();
    await createTask(taskForm);
  };
  panel.appendChild(taskForm);

  const globalBlock = el('div', 'form-group');
  const globalLabel = el('label', undefined, 'Глобальные инструкции для агентов');
  const globalText = el('textarea') as HTMLTextAreaElement;
  fetchJson<{ content: string }>(`${apiBase}/global-instructions`).then((data) => {
    globalText.value = data.content;
  });
  const saveButton = el('button', undefined, 'Сохранить инструкции');
  saveButton.className = 'secondary';
  saveButton.onclick = async (e) => {
    e.preventDefault();
    await updateGlobalInstructions(globalText);
  };
  globalBlock.append(globalLabel, globalText, saveButton);
  panel.appendChild(globalBlock);

  container.appendChild(panel);
}

function renderBoard(container: HTMLElement) {
  const panel = el('div', 'panel');
  const board = boards.find((b) => b.id === selectedBoardId);
  if (!board) {
    panel.appendChild(el('p', undefined, 'Создайте доску, чтобы начать.'));
    container.appendChild(panel);
    return;
  }

  const header = el('div');
  header.appendChild(el('h2', undefined, `${board.name} (${board.targetBranch})`));
  panel.appendChild(header);

  const layout = el('div', 'kanban');
  board.columns.forEach((column) => {
    const colEl = el('div', 'column');
    colEl.appendChild(el('h3', undefined, column.name));
    const assignedAgent = column.agentId ? agents.find((a) => a.id === column.agentId) : undefined;
    if (assignedAgent) {
      const agentTag = el('small', undefined, `Агент: ${assignedAgent.name}`);
      colEl.appendChild(agentTag);
    }

    board.tasks
      .filter((task) => task.columnId === column.id)
      .forEach((task) => {
        const card = el('div', 'card');
        card.appendChild(el('h4', undefined, task.title));
        card.appendChild(el('small', undefined, `Ветка: ${task.branchName}`));
        if (task.description) card.appendChild(el('p', undefined, task.description));
        const controls = el('div');
        const prevBtn = el('button', 'secondary', '← Назад');
        prevBtn.onclick = () => moveTask(board.id, task, -1);
        const nextBtn = el('button', undefined, 'Вперед →');
        nextBtn.style.marginLeft = '8px';
        nextBtn.onclick = () => moveTask(board.id, task, 1);
        controls.append(prevBtn, nextBtn);
        card.appendChild(controls);

        const chat = el('div', 'chat-log');
        task.chat
          .sort((a, b) => a.createdAt - b.createdAt)
          .forEach((message) => {
            const msg = el('div', 'chat-message');
            msg.appendChild(el('span', 'chat-author', `${message.author}: `));
            msg.appendChild(document.createTextNode(message.content));
            msg.appendChild(el('small', undefined, new Date(message.createdAt).toLocaleString()));
            chat.appendChild(msg);
          });
        card.appendChild(chat);
        colEl.appendChild(card);
      });

    layout.appendChild(colEl);
  });

  panel.appendChild(layout);
  container.appendChild(panel);
}

function render() {
  app.innerHTML = '';
  renderControls(app);
  renderBoard(app);
}

loadData().catch((err) => {
  app.innerHTML = `<div class="panel"><p>Не удалось загрузить данные: ${err}</p></div>`;
});
