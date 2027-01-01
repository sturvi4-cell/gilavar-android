package az.gilavar.core;

import az.gilavar.core.Content.Garment;
import az.gilavar.core.GameState.Request;
import az.gilavar.core.GameState.Trouble;

/**
 * Что происходит в лавке, пока идет время: экран показывает это людьми, облачками и звуком.
 * Вызывается посреди {@link Game#advance} (новый уровень и посреди действий игрока), поэтому менять игру отсюда нельзя.
 */
public interface ShopListener {
    /** Новый уровень и подарок в монетах. */
    default void onLevelUp(int level, double gift) {}
    /** Купили с вешалки номер rack. wanted: какой стиль искали. */
    default void onSale(int rack, Garment garment, double paid, String wanted) {}
    /** Ушла без покупки. missed: за чем пришла, если его не оказалось, тогда есть и реплика line. bare: в лавке совсем пусто. */
    default void onVisitorLeft(String wanted, Garment missed, boolean bare, String line) {}
    default void onRequest(Request request) {}
    /** Вещи принесли назад: trouble.money вернули из кассы. */
    default void onReturn(Trouble trouble) {}
}
