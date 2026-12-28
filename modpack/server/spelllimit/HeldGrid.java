package jp.taro.spelllimit;

/** A crafting grid that can wait with telling its screen about changes, and then tells it once. */
public interface HeldGrid {
    void spelllimit$hold();

    void spelllimit$release();
}
