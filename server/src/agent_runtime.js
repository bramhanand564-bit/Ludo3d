"use strict";

const { EventEmitter } = require("node:events");
const { randomUUID } = require("node:crypto");

const AGENT_DEFINITIONS = [
  { id: "creation", label: "Creation Agent", description: "Writing, brainstorming and content planning.", requires: "ai" },
  { id: "research", label: "Research Agent", description: "Web search and source-backed summaries.", requires: "tavily-and-ai" },
  { id: "phone", label: "Phone Agent", description: "Plan safe Android actions for user approval.", requires: "android-accessibility" },
  { id: "browser", label: "Browser Agent", description: "Open public HTTPS pages with user approval.", requires: "android-browser" },
  { id: "file", label: "File Agent", description: "Analyze user-selected text or extracted documents.", requires: "document-input" },
  { id: "automation", label: "Automation Agent", description: "Prepare one-time or recurring reminders for approval.", requires: "android-workmanager" },
  { id: "supervisor", label: "Supervisor Agent", description: "Review proposed task steps and safety constraints.", requires: "ai" }
];

const AGENT_IDS = new Set(AGENT_DEFINITIONS.map(agent => agent.id));
const SAFE_TASK_ID = /^[A-Za-z0-9._-]{8,100}$/;

class AgentEventBus extends EventEmitter {
  constructor({ maxEvents = 2000, maxPerTask = 40 } = {}) {
    super();
    this.maxEvents = Math.max(100, Math.min(Number(maxEvents) || 2000, 10000));
    this.maxPerTask = Math.max(10, Math.min(Number(maxPerTask) || 40, 100));
    this.events = [];
  }

  publish({ taskId, type, agent = null, detail = "" }) {
    const event = Object.freeze({
      id: randomUUID(),
      taskId,
      type,
      agent,
      detail: String(detail || "").slice(0, 240),
      occurredAt: new Date().toISOString()
    });
    this.events.push(event);
    if (this.events.length > this.maxEvents) {
      this.events.splice(0, this.events.length - this.maxEvents);
    }
    this.emit("event", event);
    return event;
  }

  list(taskId, limit = 40) {
    const safeLimit = Math.max(1, Math.min(Number(limit) || 40, this.maxPerTask));
    return this.events.filter(event => event.taskId === taskId).slice(-safeLimit);
  }
}

class AgentRuntime {
  constructor({ handlers = {}, eventBus = new AgentEventBus(), maxTasks = 200 } = {}) {
    this.handlers = new Map(Object.entries(handlers));
    this.eventBus = eventBus;
    this.maxTasks = Math.max(20, Math.min(Number(maxTasks) || 200, 1000));
    this.tasks = new Map();
  }

  catalog() {
    return AGENT_DEFINITIONS.map(agent => ({
      ...agent,
      available: typeof this.handlers.get(agent.id) === "function"
    }));
  }

  listTasks(limit = 50) {
    const safeLimit = Math.max(1, Math.min(Number(limit) || 50, 100));
    return Array.from(this.tasks.values()).slice(-safeLimit).reverse().map(task => ({ ...task }));
  }

  getTask(taskId) {
    const task = this.tasks.get(taskId);
    return task ? { ...task } : null;
  }

  getEvents(taskId, limit = 40) {
    return this.eventBus.list(taskId, limit);
  }

  async dispatch({ taskId, agent, goal, context = {} }) {
    const safeTaskId = taskId || randomUUID();
    if (!SAFE_TASK_ID.test(safeTaskId)) throw Object.assign(new Error("Invalid task ID."), { status: 400 });
    if (!AGENT_IDS.has(agent)) throw Object.assign(new Error("Unknown NAX agent."), { status: 400 });
    if (typeof goal !== "string" || goal.trim().length < 3 || goal.length > 700) {
      throw Object.assign(new Error("Task goal must contain 3–700 characters."), { status: 400 });
    }
    const handler = this.handlers.get(agent);
    if (typeof handler !== "function") {
      throw Object.assign(new Error("This agent is not configured on the NAX server."), { status: 503 });
    }

    const task = {
      id: safeTaskId,
      agent,
      status: "running",
      resultType: null,
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString()
    };
    this.tasks.set(safeTaskId, task);
    while (this.tasks.size > this.maxTasks) {
      const oldest = this.tasks.keys().next().value;
      this.tasks.delete(oldest);
    }

    this.eventBus.publish({ taskId: safeTaskId, type: "task.created", agent, detail: "Task accepted by the NAX agent runtime." });
    this.eventBus.publish({ taskId: safeTaskId, type: "agent.selected", agent, detail: "Specialist agent selected from the shared registry." });

    try {
      const result = await handler({ taskId: safeTaskId, goal: goal.trim(), context });
      const nextStatus = result && result.requiresApproval
        ? "awaiting_approval"
        : result && result.requiresInput
          ? "awaiting_input"
          : "completed";
      task.status = nextStatus;
      task.resultType = result && typeof result.type === "string" ? result.type : "result";
      task.updatedAt = new Date().toISOString();
      this.eventBus.publish({
        taskId: safeTaskId,
        type: nextStatus === "completed" ? "agent.completed" : nextStatus,
        agent,
        detail: nextStatus === "completed"
          ? "Agent returned a result."
          : nextStatus === "awaiting_approval"
            ? "Agent prepared an action that requires user approval."
            : "Agent needs additional user input."
      });
      return { task: { ...task }, result, events: this.getEvents(safeTaskId) };
    } catch (error) {
      task.status = "failed";
      task.resultType = "error";
      task.updatedAt = new Date().toISOString();
      this.eventBus.publish({ taskId: safeTaskId, type: "agent.failed", agent, detail: error.status === 503 ? "Agent dependency is not configured." : "Agent execution failed." });
      throw error;
    }
  }
}

module.exports = { AGENT_DEFINITIONS, AGENT_IDS, AgentEventBus, AgentRuntime };
