package az.gilavar.core;

/** Смещение местного времени. В Android: {@code t -> TimeZone.getDefault().getOffset(t) / 60000}. */
public interface TimeZoneRule {
    /** Сколько минут к востоку от Гринвича в этот момент (с учетом летнего времени). */
    int offsetMinutes(long utcMillis);
}
