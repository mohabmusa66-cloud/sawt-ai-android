package com.sawtai.agent.agent

import com.sawtai.agent.data.LaylaMemoryStore
import com.sawtai.agent.data.ShortcutsStore

/**
 * Shared handler for voice learning & personal friendship memory across
 * MainViewModel, LaylaFloatingAvatarService, and LaylaWakeService.
 */
object LaylaLearningHandler {
    fun tryHandle(
        rawText: String,
        memoryStore: LaylaMemoryStore,
        shortcutsStore: ShortcutsStore
    ): String? {
        val cmd = LocalCommandParser.parseLearningCommand(rawText) ?: return null
        return when (cmd) {
            is LearningCommand.SetUserName -> {
                memoryStore.userName = cmd.name
                "يا أهلاً يا ${cmd.name}! حفظت اسمك عندي، ومن دلوقتي هناديك بيه علطول."
            }
            is LearningCommand.LearnFact -> {
                memoryStore.learnFact(cmd.fact)
                val greeting = memoryStore.userName.takeIf { it.isNotBlank() }?.let { " يا $it" }.orEmpty()
                "تمام$greeting، حفظتها عندي ومش هنساها: ${cmd.fact}."
            }
            LearningCommand.RecallMemory -> {
                val name = memoryStore.userName
                val facts = memoryStore.loadFacts()
                when {
                    name.isBlank() && facts.isEmpty() ->
                        "لسه ماتعرفناش كفاية! قولي «اسمي كذا» أو «افتكري إني بحب كذا» وأنا هحفظهالك."
                    name.isNotBlank() && facts.isEmpty() ->
                        "أكيد فاكراك يا $name! بس لسه ماحكيتليش حاجة تانية عنك — تحب تقولّي؟"
                    name.isBlank() ->
                        "فاكرة عنك: ${facts.take(5).joinToString("، ")}. قولي اسمك كمان عشان أناديك بيه!"
                    else ->
                        "طبعاً فاكراك يا $name! وعارفة عنك: ${facts.take(5).joinToString("، ")}."
                }
            }
            LearningCommand.ForgetMemory -> {
                memoryStore.clearAll()
                "تمام، مسحت كل اللي كنت فاكراه عنك — نبدأ من الأول على نضيف."
            }
            is LearningCommand.TeachSkill -> {
                shortcutsStore.add(cmd.trigger, cmd.command)
                "عاش! اتعلمت مهارة جديدة: لما تقولي «${cmd.trigger}» هنفّذ «${cmd.command}»."
            }
            LearningCommand.ListSkills -> {
                val list = shortcutsStore.loadAll()
                if (list.isEmpty()) {
                    "لسه ما علمتنيش مهارات جديدة. جرب تقولي: اتعلمي لما أقول كذا اعمل كذا."
                } else {
                    val preview = list.take(5).joinToString("، ") { "«${it.triggerPhrase}»" }
                    "بعرف ${list.size} مهارات، منها: $preview."
                }
            }
        }
    }
}
