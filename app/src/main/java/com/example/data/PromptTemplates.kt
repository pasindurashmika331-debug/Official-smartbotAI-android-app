package com.example.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.ui.graphics.vector.ImageVector

enum class PromptCategory(val label: String) {
    ALL("All"),
    SINHALA("Sinhala"),
    WRITING("Writing"),
    STUDY("Study"),
    CODING("Coding"),
    BUSINESS("Business")
}

data class PromptTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val prompt: String,
    val category: PromptCategory,
    val icon: ImageVector
)

object PromptTemplates {
    val quickStarters = listOf(
        PromptTemplate(
            id = "starter_sinhala",
            title = "Translate සිංහල",
            subtitle = "English ↔ Sinhala",
            prompt = "Translate the following paragraph clearly into natural Sinhala and keep the tone friendly:\n\n",
            category = PromptCategory.SINHALA,
            icon = Icons.Rounded.Translate
        ),
        PromptTemplate(
            id = "starter_explain",
            title = "Explain simply",
            subtitle = "Step by step",
            prompt = "Explain this topic in simple, easy-to-understand language with a real-life example:\n\n",
            category = PromptCategory.STUDY,
            icon = Icons.Rounded.Lightbulb
        ),
        PromptTemplate(
            id = "starter_code",
            title = "Code helper",
            subtitle = "Debug & build",
            prompt = "Write clean, well-explained code and highlight any key edge cases for:\n\n",
            category = PromptCategory.CODING,
            icon = Icons.Rounded.Code
        ),
        PromptTemplate(
            id = "starter_write",
            title = "Polish writing",
            subtitle = "Emails & captions",
            prompt = "Rewrite this message so it sounds clear, confident, and polished:\n\n",
            category = PromptCategory.WRITING,
            icon = Icons.Rounded.EditNote
        )
    )

    val allTemplates = listOf(
        PromptTemplate(
            id = "si_email",
            title = "Sinhala Formal Letter",
            subtitle = "Official request or letter in clean Sinhala",
            prompt = "සිංහලෙන් විධිමත් ලිපියක් (formal letter) ලියන්න. මාතෘකාව: ",
            category = PromptCategory.SINHALA,
            icon = Icons.Rounded.Translate
        ),
        PromptTemplate(
            id = "si_caption",
            title = "Social Media Caption",
            subtitle = "Catchy Sinhala + English captions",
            prompt = "Create 3 catchy social media captions (1 in Sinhala, 1 in Singlish, 1 in English) for a post about: ",
            category = PromptCategory.SINHALA,
            icon = Icons.Rounded.AutoAwesome
        ),
        PromptTemplate(
            id = "wr_email",
            title = "Professional Email",
            subtitle = "Polite, crisp business or job email",
            prompt = "Draft a clear, polite, professional email for the following purpose:\n\n",
            category = PromptCategory.WRITING,
            icon = Icons.Rounded.EditNote
        ),
        PromptTemplate(
            id = "wr_summary",
            title = "Summarize Notes",
            subtitle = "Key bullet points from long text",
            prompt = "Summarize the following text into short, crisp bullet points with key takeaways:\n\n",
            category = PromptCategory.WRITING,
            icon = Icons.Rounded.EditNote
        ),
        PromptTemplate(
            id = "st_plan",
            title = "7-Day Study Plan",
            subtitle = "Structured schedule for exams",
            prompt = "Build a realistic 7-day study plan with daily goals and quick review sessions for: ",
            category = PromptCategory.STUDY,
            icon = Icons.Rounded.School
        ),
        PromptTemplate(
            id = "st_quiz",
            title = "Practice Quiz",
            subtitle = "5 questions with answers explained",
            prompt = "Create a 5-question multiple-choice quiz with short answer explanations on the topic: ",
            category = PromptCategory.STUDY,
            icon = Icons.Rounded.School
        ),
        PromptTemplate(
            id = "cd_debug",
            title = "Find & Fix Bug",
            subtitle = "Paste code or error log for a fix",
            prompt = "Help me find the root cause and fix this code error cleanly:\n\n",
            category = PromptCategory.CODING,
            icon = Icons.Rounded.Code
        ),
        PromptTemplate(
            id = "cd_arch",
            title = "Feature Blueprint",
            subtitle = "Step-by-step plan before coding",
            prompt = "Break down the architecture, files, and edge cases needed to build: ",
            category = PromptCategory.CODING,
            icon = Icons.Rounded.Code
        ),
        PromptTemplate(
            id = "bz_ideas",
            title = "Content & Growth Ideas",
            subtitle = "Fresh ideas for a page or business",
            prompt = "Give me 10 practical, high-engagement ideas to grow a small business or page focused on: ",
            category = PromptCategory.BUSINESS,
            icon = Icons.Rounded.WorkOutline
        ),
        PromptTemplate(
            id = "bz_pitch",
            title = "Quick Product Pitch",
            subtitle = "Short persuasive sales description",
            prompt = "Write a compelling, honest short product description highlighting real benefits for: ",
            category = PromptCategory.BUSINESS,
            icon = Icons.Rounded.WorkOutline
        )
    )
}
