package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;

/**
 * The final drops of a player who lost their inventory. Soulbound Rift takes its share first,
 * then Soul Link and Soulforged can save what remains.
 */
public final class SoulDropsEvent extends AdaptEvent {
  private final PlayerDeathEvent death;

  public SoulDropsEvent(PlayerDeathEvent death) {
    this.death = death;
  }

  public PlayerDeathEvent death() {
    return death;
  }
}
