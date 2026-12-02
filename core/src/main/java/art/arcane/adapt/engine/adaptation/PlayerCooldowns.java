package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.volmlib.util.math.M;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Last-use gates keyed by player (or target) id. A gate owned by an adaptation shows its cooldown on the client HUD
 * whenever it is marked with its length, {@link #mark(UUID, long)}; {@link #mark(UUID)} stays silent, for input
 * debounce, proc gates and gates keyed by something other than the player. Entries outlast the player's quit, so a
 * relog does not reset a running cooldown; {@link #forgetExpired()} drops the ones that cannot still be running.
 */
public final class PlayerCooldowns implements Cooldowns {
  private final Map<UUID, Long> lastUse;
  private final Adaptation<?> owner;
  private final AtomicLong longestMillis = new AtomicLong();

  PlayerCooldowns(Map<UUID, Long> lastUse, Adaptation<?> owner) {
    this.lastUse = lastUse;
    this.owner = owner;
  }

  @Override
  public boolean isReady(UUID id, long cooldownMs) {
    seen(cooldownMs);
    Long last = lastUse.get(id);
    if (last == null) {
      return true;
    }
    if (M.ms() - last < cooldownMs) {
      return false;
    }
    lastUse.remove(id, last);
    return true;
  }

  @Override
  public void mark(UUID id) {
    lastUse.put(id, M.ms());
  }

  /** Marks the gate and shows a {@code cooldownMs} cooldown glyph to {@code id} when it is a player with the client HUD. */
  @Override
  public void mark(UUID id, long cooldownMs) {
    seen(cooldownMs);
    long now = M.ms();
    lastUse.put(id, now);
    if (owner != null) {
      AbilityGlyphs.cooldown(id, owner, now, cooldownMs);
    }
  }

  @Override
  public long remaining(UUID id, long cooldownMs) {
    seen(cooldownMs);
    Long last = lastUse.get(id);
    if (last == null) {
      return 0;
    }
    return Math.max(0, cooldownMs - (M.ms() - last));
  }

  /** Opens the gate early; a shown glyph goes away with it. */
  @Override
  public void clear(UUID id) {
    if (lastUse.remove(id) != null && owner != null) {
      AbilityGlyphs.clear(id, owner, HudGlyph.COOLDOWN);
    }
  }

  @Override
  public void shorten(UUID id, long cooldownMs, long millis) {
    Long last = lastUse.computeIfPresent(id, (UUID key, Long at) -> at - Math.max(0L, millis));
    if (last == null || owner == null) {
      return;
    }
    if (M.ms() - last >= cooldownMs) {
      clear(id);
    } else {
      AbilityGlyphs.cooldown(id, owner, last, cooldownMs);
    }
  }

  @Override
  public void clearExpired(long cooldownMs) {
    seen(cooldownMs);
    long now = M.ms();
    lastUse.values().removeIf(last -> now - last >= cooldownMs);
  }

  /**
   * Drops every entry older than the longest cooldown this gate was ever asked about; an entry marked before any
   * length was known goes too.
   */
  void forgetExpired() {
    long now = M.ms();
    long longest = longestMillis.get();
    lastUse.values().removeIf((Long last) -> now - last >= longest);
  }

  void forgetAll() {
    lastUse.clear();
  }

  private void seen(long cooldownMs) {
    if (cooldownMs > longestMillis.get()) {
      longestMillis.accumulateAndGet(cooldownMs, Math::max);
    }
  }
}
