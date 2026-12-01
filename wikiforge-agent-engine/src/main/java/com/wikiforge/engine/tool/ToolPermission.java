package com.wikiforge.engine.tool;

/**
 * 工具权限级——引擎强制执行的安全边界（不是工具自觉，是引擎拦截）。
 * mini-agent 的做法是工具自己返回"待人工确认"，模型可以无视；
 * 这里升级为：WRITE_NEEDS_APPROVAL 的工具在执行前必须过 ApprovalHandler，
 * 不通过就根本不执行。stage-7 会把 handler 接到审核 UI 上。
 */
public enum ToolPermission {
    /** 只读：随便调 */
    READ,
    /** 写操作：必须人工确认才执行 */
    WRITE_NEEDS_APPROVAL
}
