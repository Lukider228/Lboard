package dev.lukider.lboard;

/**
 * Куда метил палец. Касание у края клавиши спорное, и тогда помогает словарь: какая из соседних букв
 * вероятнее продолжает набранное, как у Gboard и iPhone. В середине клавиши решает только место касания,
 * а у слова, которого нет в словаре, у его начала нет продолжений, и оно ни к чему не тянет.
 */
final class Aim {
    interface Prior { double weight(String prefix); }

    static float SX = 0.30f, SY = 0.36f;         // разброс касаний вокруг цели, в ширинах клавиши
    static float CORE = 0.25f;                   // ближе к середине (доля клетки) решает только место касания
    static float BETA = 0.7f;                    // вес словаря против места касания

    /**
     * letters: буквы-кандидаты; dx, dy: касание от их середин в ширинах клавиши; geo: на какую попал палец;
     * gx, gy: касание от середины этой клетки в долях её ширины и высоты. Ответ: номер кандидата.
     */
    static int pick(String prefix, char[] letters, float[] dx, float[] dy, int n, int geo, float gx, float gy, Prior prior) {
        return pick(prefix, letters, dx, dy, n, geo, gx, gy, prior, null);
    }

    static float CLEAR = 4.0f;                   // насколько одна буква должна быть вероятнее, чтобы словарь не спрашивать

    /**
     * С касаниями пользователя (Touch): у каждой буквы своя середина (куда он в неё на самом деле попадает) и свой
     * разброс. Явное попадание решает само место, спорное (разница меньше CLEAR) ещё и словарь.
     */
    static int pick(String prefix, char[] letters, float[] dx, float[] dy, int n, int geo, float gx, float gy, Prior prior, Touch touch) {
        if (touch != null && n >= 2 && geo >= 0) {
            double[] sp = new double[n];
            boolean any = false;
            for (int i = 0; i < n; i++) {
                float[] t = touch.of(letters[i]);
                if (t != null) any = true;
                float mx = t == null ? 0 : t[0], my = t == null ? 0 : t[1], sx = t == null ? SX : t[2], sy = t == null ? SY : t[3];
                float ex = dx[i] - mx, ey = dy[i] - my;
                sp[i] = -(ex * ex / (2 * sx * sx) + ey * ey / (2 * sy * sy)) - Math.log(sx * sy);
            }
            if (any) {
                int best = 0, second = -1;
                for (int i = 1; i < n; i++) if (sp[i] > sp[best]) best = i;
                for (int i = 0; i < n; i++) if (i != best && (second < 0 || sp[i] > sp[second])) second = i;
                boolean lmOk = prior != null && prefix != null;
                double w0 = lmOk ? prior.weight(prefix) : 0;
                if (!lmOk || w0 <= 0 || second < 0 || sp[best] - sp[second] >= CLEAR) return best;
                double top = -1e300;
                for (int i = 0; i < n; i++) {
                    double v = sp[i] + BETA * Math.log(prior.weight(prefix + letters[i]) + 0.01 * w0 + 1);
                    if (v > top) { top = v; best = i; }
                }
                return best;
            }
        }
        if (prior == null || prefix == null || n < 2 || geo < 0) return geo;
        if (Math.abs(gx) < CORE && Math.abs(gy) < CORE) return geo;
        double w0 = prior.weight(prefix);
        if (w0 <= 0) return geo;
        int best = geo;
        double top = -1e300;
        for (int i = 0; i < n; i++) {
            double sp = -(dx[i] * dx[i] / (2 * SX * SX) + dy[i] * dy[i] / (2 * SY * SY));
            double lm = BETA * Math.log(prior.weight(prefix + letters[i]) + 0.01 * w0 + 1);
            if (sp + lm > top) { top = sp + lm; best = i; }
        }
        return best;
    }
}
