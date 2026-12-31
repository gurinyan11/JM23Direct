package jp.jm23.direct;

/** Immutable session snapshot. A retained value is for display only. */
final class Reception {
    static final long MAX_AGE_MS = 2500;
    static final Reception EMPTY = new Reception(null, 0, 0, 0, 0, 0, false, -1);
    final Ecu.Sample sample;
    final int clean, warned, partial, invalid;
    final long last, elapsed;
    final boolean holding;

    private Reception(Ecu.Sample sample, long last, int clean, int warned, int partial,
                      int invalid, boolean holding, long elapsed) {
        this.sample=sample;
        this.last=last;
        this.clean=clean;
        this.warned=warned;
        this.partial=partial;
        this.invalid=invalid;
        this.holding=holding;
        this.elapsed=elapsed;
    }
    int count() { return clean + warned + partial; }
    boolean fresh(long now) { return sample!=null && now-last < MAX_AGE_MS; }

    Reception next(Ecu.Sample value, long now, long duration) {
        if (value==null) {
            boolean keep=fresh(now);
            return new Reception(keep ? sample : null, last, clean, warned, partial,
                    invalid+1, keep, duration);
        }
        return new Reception(value, now, clean + (!value.overflow ? 1 : 0),
                warned + (value.overflow && !value.partial ? 1 : 0),
                partial + (value.partial ? 1 : 0), invalid, false, duration);
    }
}
