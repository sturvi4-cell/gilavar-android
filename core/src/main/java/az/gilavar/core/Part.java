package az.gilavar.core;

/** Общая основа частей игры: у каждой под рукой состояние, контент и соседи. */
abstract class Part {
    final Game game;
    final GameState state;
    final Content content;

    Part(Game game) {
        this.game = game;
        this.state = game.state;
        this.content = game.content;
    }
}
