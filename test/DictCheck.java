package dev.lukider.lboard;
import java.io.FileInputStream;
public class DictCheck {
  public static void main(String[] a) throws Exception {
    long t0 = System.currentTimeMillis();
    Dict ru = new Dict("ru", Dict.joined(new FileInputStream("/root/phone/lboard/assets/ru.txt"), new FileInputStream("/root/phone/lboard/assets/ru-extra.txt")), Layout.ru().neighbors(), null);
    Dict en = new Dict("en", Dict.joined(new FileInputStream("/root/phone/lboard/assets/en.txt"), new FileInputStream("/root/phone/lboard/assets/en-extra.txt")), Layout.en().neighbors(), null);
    ru.setMore(WordSet.load(new FileInputStream("/root/phone/lboard/assets/ru-more.txt"))); if (!"0".equals(System.getenv("LEX"))) ru.setLexicon(new Lexicon(new java.io.FileInputStream("/root/phone/lboard/assets/ru-forms.bin")));
    en.setMore(WordSet.load(new FileInputStream("/root/phone/lboard/assets/en-more.txt")));
    System.out.println("загрузка " + (System.currentTimeMillis() - t0) + " мс; соседи д: " + Layout.ru().neighbors().get('д') + ", ч: " + Layout.ru().neighbors().get('ч'));
    String[] words = a.length > 0 ? a : new String[]{"уде","чвои","Уде","прив","привет","кринж","щас","норм","опечатки","сорян","клавв","тебч","спасиьо","пожалуйтса","нащ","делать","сделаю","крч","мб","хз","лол","изза","незнаю","ваше","свою","колдуны","пиши","ок","teh","thier","hello","recieve"};
    // прогрев, как у живой клавиатуры после первых слов
    for (int k = 0; k < 3; k++) for (String w : words) (w.matches("[a-zA-Z']+") ? en : ru).suggest(w);
    for (String w : words) {
      Dict d = w.matches("[a-zA-Z']+") ? en : ru;
      long s = System.nanoTime();
      Dict.Result r = d.suggest(w);
      long us = (System.nanoTime() - s) / 1000;
      System.out.printf("%-12s -> %s%-12s  | варианты: %s, %s  | %d мкс%n", w, r.autoFix ? "ИСПРАВИТ на " : (r.typedKnown ? "оставит     " : "не знает    "), r.autoFix ? r.best : "", r.alt1, r.alt2, us);
    }
  }
}
