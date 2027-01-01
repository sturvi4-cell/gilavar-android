package az.gilavar.core;

/** Все числа баланса. Подобраны симуляцией: менять их стоит вместе с прогоном, а не на глаз. */
public final class Balance {
    private Balance() {}

    public static final double MINUTE = 6e4, HOUR = 36e5, DAY = 864e5;
    /** Шаг внутренних часов лавки. */
    public static final double TICK = 1e4;

    // ---- поток людей
    /** Прохожих в день у самой маленькой лавки. */
    static final double FOOT = 4, SIZE_POWER = .6, SIGN = 1.06;
    /** Людей в зале: в начале и самое большее. */
    static final int CROWD_MIN = 3, CROWD_TOP = 8;
    /** Какая доля вошедших без хозяйки остается ее ждать; сколько минут человек ходит по залу. */
    static final double CROWD_WAIT = .5, STAY_MIN = 9;
    /** Хозяйка на месте: во столько раз больше людей, но не меньше стольких в час. */
    static final double ONLINE = 1.7, ONLINE_MIN = 2.2;
    /** Вошедшая ждет совета; не дождалась и выбирает сама (на шаг часов). */
    static final double ASK = .5, GIVE_UP = .06;
    /** Постоянные: прибавка за покупку, предел на вешалку, визитов в день, сколько остается за сутки. */
    static final double REGULAR_BUY = .05, REGULAR_CAP = 14, REGULAR_VISITS = .12, REGULAR_KEEP = .988;
    /** Доля дневного потока по часам, местное время. */
    static final double[] HOURS = {0, 0, 0, 0, 0, 0, 0, 0, .005, .015, .05, .07, .09, .09, .08, .08, .08, .1, .12, .11, .07, .03, .007, .003};

    // ---- спрос и покупка
    /** Вес «ничего не купить» и как его уменьшает примерочная. */
    static final double LEAVE = 1.35, LEAVE_STEP = .93;
    /** Не нашла своего и смотрит другое; потеря репутации, когда пусто совсем. */
    static final double SUBSTITUTE = .5, EMPTY_REP = .25;
    static final double HOT_DEMAND = 3.5, COLD_DEMAND = .3, HOT_PRICE = 1.5, FIRST_DAY_WAVE = 1.08, COLD_PRICE = .65;
    /** Вторая черта вещи совпала с желанием; не совпало ничего. */
    static final double SECOND_STYLE = .4, OTHER_STYLE = .06;
    /** Закупка в долях цены. */
    static final double COST = .5;
    /** Свежесть: часов без потерь, потом минус доля в день, не ниже. */
    static final double FRESH_HOURS = 144, STALE_DAY = .07, STALE_MIN = .5;
    /** Хотят то, что на хозяйке: сама вещь и ее стиль. */
    static final double WEAR_ITEM = 1.5, WEAR_STYLE = 1.15;
    static final double HALL_BEST = 1.25, HALL_NO_STOCK = .25;
    static final int FINDS_A_DAY = 5;
    /** Открыла коробку в первые OPEN_WINDOW часов: сутки дороже на OPEN_BONUS. */
    static final double OPEN_BONUS = .1, OPEN_BONUS_HOURS = 24, OPEN_WINDOW = 12;
    /** Насыщение: какая доля дневного потока одной модели уже много. */
    static final double SATURATION = .2, SATURATION_MIN = 3;

    // ---- опыт и звезды
    static final double XP = .25, NEED_BASE = .35, NEED_LEVEL = .055, NEED_LATE = 3, NEED_LATE_FROM = 22;
    static final double STAR_PRICE = .04;
    static final int[] STARS = {4, 12, 35, 90, 220};

    // ---- просьбы
    static final double REQUEST_MINUTES = 240, REQUEST_LEVEL = .012;
    static final int REQUEST_CAP = 4;
    static final double[] REQUEST_PAY = {.6, 1, 1.35, 1.75};
    /** Сколько часов ждут: постоянные, разовые, гости книги. */
    static final double WAIT_FRIEND = 48, WAIT_STRANGER = 36, WAIT_BOOK = 96;
    /** С этого уровня приходят гости книги, если QUIET часов ничего не случалось. */
    static final int GUEST_BOOK_LEVEL = 16;
    static final double QUIET = 23;

    // ---- витрина, мастерская
    static final double WINDOW = .25, WINDOW_HOURS = 48, SEW_HOURS = 10, SEW_PRICE = 1.3, SKETCH_PRICE = 1.5;
    static final int SEW_COUNT = 3;

    // ---- репутация, слухи, обещания
    static final double REP_START = 40, REP_LOW = .4, REP_K = .012, REP_UP = .6, REP_FORGIVE_BELOW = 40, REP_DRIFT = .08, REP_FLOOR = 35;
    static final double GOSSIP = .06, GOSSIP_MAX = 5, GOSSIP_HOURS = 20;
    static final double DEAL_PRICE = 1.55, DEAL_FINE = .6;
    /** За сколько часов виден точный прогноз ветра: без барометра и с ним. */
    static final double[] FORECAST_HOURS = {36, 54, 78, 120};

    // ---- жизнь хозяйки
    static final double PAY = .15, RENT = .06, WAGE = .02, MOOD_SPEED = .22, AWAY_HOURS = 48, CHARM = .30, MOOD_FOOT = .30, MOOD_SELL = .16;
    static final double[] LIFE_COST = {.03, .065, .115, .18, .28}, LIFE_MOOD = {34, 54, 70, 84, 95};
    static final double EVENT_HOURS = 60, EVENT_SPREAD = 110;
    /** Наименьший дневной бюджет, в ценах новой коллекции. */
    static final double BUDGET_MIN = 3;

    // ---- размеры и подарки
    static final int RACK_CAP = 4, STORE_CAP = 12, STORE_STEP = 12;
    static final double LEVEL_GIFT = 1.5, LETTER = 1, FIND = .08, SHOW = .055;
    /** Первый заказ в игре привозит сосед через столько минут. */
    static final double FIRST_ORDER_MINUTES = 45;
    /** Большие дела начинаются с этого уровня. */
    static final int SAGA_LEVEL = 22;

    // ---- часы телефона
    /** Разница, которую не замечаем (минуты); сколько часов не верим скачку вперед; сколько ждем после скачка назад. */
    static final double CLOCK_GRACE = 5, CLOCK_LAG = 12, CLOCK_FREEZE = 24;
}
