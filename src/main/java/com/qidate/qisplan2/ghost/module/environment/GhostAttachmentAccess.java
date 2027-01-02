package com.qidate.qisplan2.ghost.module.environment;



/** 插入/附着能力端口；模块只看媒介和结果，不接触附着容器或载体身份。 */
public interface GhostAttachmentAccess {
    GhostAttachmentAccess NONE = new GhostAttachmentAccess() {};
    /** 仅公开自己的附着方式，作用域和目标身份由框架持有。 */
    default GhostAttachmentKind kind() { return null; }
    /** 是否仍然处于插入状态；只由附着适配器解释。 */
    default boolean embedded() { return kind() == GhostAttachmentKind.INSERT; }
}
