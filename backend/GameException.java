public class GameException extends Exception {
    public GameException(String message) { super(message); }
}
class InsufficientCreditsException extends GameException {
    public InsufficientCreditsException() { super("You do not have enough credits."); }
}
class InvalidTradeException extends GameException {
    public InvalidTradeException(String message) { super(message); }
}
class DuplicatePlayerException extends GameException {
    public DuplicatePlayerException() { super("That player name is already taken."); }
}
class InvalidInputException extends GameException {
    public InvalidInputException(String message) { super(message); }
}
