package dev.lukider.lboard;

/**
 * Кнопка "Исправить": быстрая проверка без ИИ. Есть сеть: LanguageTool (`Proof.check`, ответ за секунду-две),
 * нет сети или проверка занята: свой словарь (`Proof.local`, мгновенно). Только по нажатию, из полей паролей и
 * инкогнито никогда, и никаких проверок заранее.
 */
final class Fixer {
    /** Исправленный текст с правками; null, если исправить не вышло (причина в err[0]). */
    static Proof.Fix fix(String text, String lang, Dict dict, String[] err) {
        Proof.Fix f = Proof.check(text, lang, dict, err);
        if (f != null) return f;
        KeysService.log("исправить: без сети, своим словарём (" + err[0] + ")");
        err[0] = null;
        return Proof.local(text, dict);
    }
}
