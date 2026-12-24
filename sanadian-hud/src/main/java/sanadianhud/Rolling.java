package sanadianhud;

/** One of the game's own lists, which rolls instead of jumping when the mouse wheel turns. */
public interface Rolling {
	/** Moves it on by one frame. */
	void sanadianhud$roll();

	/** The part of the way that the game's own places leave out, because they are whole numbers. */
	float sanadianhud$rest();
}
