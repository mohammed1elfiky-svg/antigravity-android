package com.antigravity.launcher.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class ProjectShortcut(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val note: String = "",
    val pinned: Boolean = true,
    val colorIndex: Int = 0
)

@Serializable
data class PromptTemplate(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String,
    val content: String
)

data class SlashCommandItem(
    val command: String,
    val title: String,
    val description: String
)

@Serializable
data class AppSettings(
    val defaultUrl: String = DEFAULT_ANTIGRAVITY_URL,
    val autoLaunchOnStart: Boolean = false,
    val slashCopyAndOpen: Boolean = true,
    val keepScreenOn: Boolean = false,
    val preferredBrowserPackage: String = "" // empty = auto-select best Custom Tabs browser
)

data class BrowserOption(
    val packageName: String,
    val label: String
)

@Serializable
data class AppBackupData(
    val version: Int = 1,
    val settings: AppSettings = AppSettings(),
    val shortcuts: List<ProjectShortcut> = emptyList(),
    val prompts: List<PromptTemplate> = emptyList()
)

const val DEFAULT_ANTIGRAVITY_URL = "https://antigravity.google"

object DefaultData {
    val slashCommands: List<SlashCommandItem> = listOf(
        SlashCommandItem(
            command = "/plan ",
            title = "تخطيط خطوة بخطوة",
            description = "يضع خطة مفصلة قبل كتابة الكود للمهام المعقدة"
        ),
        SlashCommandItem(
            command = "/goal ",
            title = "هدف متكامل",
            description = "يعمل بتركيز عميق ولا يتوقف حتى يكتمل الهدف تماماً"
        ),
        SlashCommandItem(
            command = "/teamwork ",
            title = "فريق وكلاء",
            description = "يشغّل فريقاً من الوكلاء للتعاون على المشاريع الكبيرة"
        ),
        SlashCommandItem(
            command = "/grill-me ",
            title = "نقاش وتدقيق",
            description = "يسألك أسئلة تفاعلية لحسم قرارات التصميم قبل البدء"
        )
    )

    val defaultShortcuts: List<ProjectShortcut> = listOf(
        ProjectShortcut(
            id = "shortcut-main",
            title = "Antigravity الرئيسية",
            url = DEFAULT_ANTIGRAVITY_URL,
            note = "الصفحة الرئيسية لبدء المحادثات والمشاريع",
            pinned = true,
            colorIndex = 0
        ),
        ProjectShortcut(
            id = "shortcut-docs",
            title = "توثيق Antigravity",
            url = "https://antigravity.google/docs/",
            note = "دليل الاستخدام والأدوات والإعدادات",
            pinned = true,
            colorIndex = 1
        )
    )

    val defaultPrompts: List<PromptTemplate> = listOf(
        PromptTemplate(
            id = "prompt-plan",
            title = "تخطيط ميزة جديدة",
            category = "تطوير",
            content = "/plan أريد بناء الميزة التالية في المشروع: [اكتب الوصف هنا]. اعرض لي الخطة خطوة بخطوة قبل التعديل."
        ),
        PromptTemplate(
            id = "prompt-bug",
            title = "إصلاح خطأ (Bug Fix)",
            category = "إصلاح",
            content = "لدي خطأ في المشروع:\n- المشكلة: [صف المشكلة]\n- رسالة الخطأ: [الصق الخطأ]\nابحث عن السبب الجذري وأصلحه ثم تحقق من البناء والاختبارات."
        ),
        PromptTemplate(
            id = "prompt-review",
            title = "مراجعة كود وتلخيص",
            category = "مراجعة",
            content = "راجع آخر التعديلات في المشروع ولخص لي باختصار: 1) ما تم إنجازه 2) أي مشاكل محتملة 3) تحسينات مقترحة."
        ),
        PromptTemplate(
            id = "prompt-goal",
            title = "مهمة متكاملة حتى الاكتمال",
            category = "أتمتة",
            content = "/goal أريد تنفيذ المهمة التالية بالكامل مع التأكد من نجاح البناء والاختبارات قبل التوقف:\n"
        ),
        PromptTemplate(
            id = "prompt-ui",
            title = "تحسين واجهة المستخدم",
            category = "تصميم",
            content = "حسّن تصميم واجهة [اسم الشاشة/الصفحة] لتكون عصرية وسهلة الاستخدام على الجوال مع دعم كامل للغة العربية (RTL) والوضع الداكن."
        )
    )
}
