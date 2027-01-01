package az.gilavar.core;

import static az.gilavar.core.Balance.*;

import java.time.LocalDate;

/** Местное время лавки и подписи к датам. */
public final class LocalTime extends Part {
    private final TimeZoneRule phoneZone;

    LocalTime(Game game, TimeZoneRule phoneZone) {
        super(game);
        this.phoneZone = phoneZone;
    }

    int offsetMinutes(double t) { return state.timeZone == null ? phoneZone.offsetMinutes((long) t) : state.timeZone; }

    /** Закрепить пояс; null: снова брать у телефона. Сроки от этого не сдвигаются, меняются только подписи и часы работы. */
    public void setTimeZone(Integer minutesEast) { state.timeZone = minutesEast; }

    private double local(double t) { return t + offsetMinutes(t) * MINUTE; }

    /** Час от 0 до 24 с дробной частью. */
    public double hour(double t) { return (local(t) % DAY + DAY) % DAY / HOUR; }

    int hourIndex(double t) { return (int) hour(t); }

    private long dayNumber(double t) { return (long) Math.floor(local(t) / DAY); }

    /** «завтра в 9:00», «в четверг в 18:00», «12 марта в 10:00». */
    public String when(double at, double now, boolean withClock) {
        long day = dayNumber(at), ahead = day - dayNumber(now);
        String text;
        if (ahead == 0) text = "сегодня";
        else if (ahead == 1) text = "завтра";
        else if (ahead > 1 && ahead < 7) text = content.days.get((int) Math.floorMod(day + 4, 7L));
        else {
            LocalDate date = LocalDate.ofEpochDay(day);
            text = date.getDayOfMonth() + " " + content.months.get(date.getMonthValue() - 1);
        }
        if (!withClock) return text;
        int minute = (int) (((long) Math.floor(local(at)) - day * (long) DAY) / (long) MINUTE);
        return text + " в " + minute / 60 + (minute % 60 < 10 ? ":0" : ":") + minute % 60;
    }
}
