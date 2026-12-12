package com.huiguang.mindmap.ui.nav

enum class AppRoute {
    HOME,
    /** 1.3.80: the AI workspace (OCR / vision / LLM formatting). */
    AI,
    /**
     * 1.3.81: the free 对话 page — its own bottom-bar destination, separate from the
     * AI workspace. Any local LLM/VLM model, no preset prompt, adjustable params.
     */
    CHAT,
    SETTINGS,
    /**
     * U5 (N10): the four-page first-run guide. Not a bottom-bar destination and not
     * a page you can navigate back to — it is entered once from the launch route and
     * left for good through its own "开启绘光之旅" button (Debug can replay it).
     */
    OOBE,
    /** P6-1: secondary page under Settings; not a bottom-bar destination. */
    MODELS,
    EDITOR,
    DEBUG;

    val isPrimary: Boolean
        get() = this == HOME || this == AI || this == CHAT || this == SETTINGS
}
