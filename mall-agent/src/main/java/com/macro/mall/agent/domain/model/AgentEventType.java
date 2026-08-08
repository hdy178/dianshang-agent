package com.macro.mall.agent.domain.model;

public enum AgentEventType {
    MESSAGE_STARTED,
    TEXT_DELTA,
    TOOL_STARTED,
    TOOL_COMPLETED,
    TOOL_FAILED,
    ARTIFACT_UPDATED,
    ACTION_REQUIRED,
    MESSAGE_COMPLETED,
    MESSAGE_FAILED
}
