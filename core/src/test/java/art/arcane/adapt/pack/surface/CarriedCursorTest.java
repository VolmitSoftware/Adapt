package art.arcane.adapt.pack.surface;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A window reopened for a new title keeps the stack on the cursor, and a stack is never lost or doubled on the way. */
class CarriedCursorTest {
  /** One player's cursor and inventory, recording where every stack went. */
  private static final class Hand implements CarriedCursor.Hand<String> {
    private String cursor;
    private final List<String> inventory = new ArrayList<>();

    private Hand(String cursor) {
      this.cursor = cursor;
    }

    @Override
    public String take() {
      String taken = cursor;
      cursor = null;
      return taken;
    }

    @Override
    public void put(String item) {
      cursor = item;
    }

    @Override
    public void stow(String item) {
      inventory.add(item);
    }

    /** Every stack the player holds anywhere. */
    private List<String> held() {
      List<String> all = new ArrayList<>(inventory);
      if (cursor != null) {
        all.add(cursor);
      }
      return all;
    }
  }

  @Test
  void theStackStaysOnTheCursorOfTheNewWindow() {
    Hand hand = new Hand("diamond_sword");
    List<String> closedWith = new ArrayList<>();

    boolean opened = CarriedCursor.carry(hand, () -> {
      closedWith.add(String.valueOf(hand.cursor));
      return true;
    });

    assertThat(opened).isTrue();
    assertThat(closedWith).containsExactly("null");
    assertThat(hand.cursor).isEqualTo("diamond_sword");
    assertThat(hand.held()).containsExactly("diamond_sword");
  }

  @Test
  void aRefusedOpenStowsTheStack() {
    Hand hand = new Hand("diamond_sword");

    boolean opened = CarriedCursor.carry(hand, () -> false);

    assertThat(opened).isFalse();
    assertThat(hand.cursor).isNull();
    assertThat(hand.held()).containsExactly("diamond_sword");
  }

  @Test
  void aFailedOpenStowsTheStackAndRethrows() {
    Hand hand = new Hand("diamond_sword");

    assertThatThrownBy(() -> CarriedCursor.carry(hand, () -> {
      throw new IllegalStateException("refused");
    })).isInstanceOf(IllegalStateException.class);

    assertThat(hand.held()).containsExactly("diamond_sword");
  }

  @Test
  void anEmptyCursorJustOpens() {
    Hand hand = new Hand(null);

    assertThat(CarriedCursor.carry(hand, () -> true)).isTrue();
    assertThat(hand.held()).isEmpty();
  }
}
