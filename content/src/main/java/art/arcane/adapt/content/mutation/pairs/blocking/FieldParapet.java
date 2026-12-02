package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility.Guard;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Architect, first ability: hold Bastion Stance with a block stack in your main hand and a wall of
 * that block rises in front of you. It folds back into your stack when the stance drops.
 */
public final class FieldParapet extends WallMoves<FieldParapet.Config> {
  private static final Rgb RISE = Rgb.of(0xC9B98F);
  private final Map<UUID, Raised> raised = new ConcurrentHashMap<>();
  private final Map<UUID, Long> nextRaise = playerState();

  public FieldParapet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick_wall"));
    setInterval(250);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    for (Map.Entry<UUID, Raised> entry : raised.entrySet()) {
      PlayerRef p = AdaptApi.platform().host().player(entry.getKey());
      fold(p, entry.getValue());
    }
    raised.clear();
    wall.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().heightByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().foldCooldownMillisByLevel, level), 0), 3);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> watch(p, now));
      }
    }
  }

  private void watch(PlayerRef p, long now) {
    Raised up = raised.get(p.uuid());
    boolean holding = Guard.inStance(p) && getActiveLevel(p) > 0 && usable();
    if (up != null) {
      if (!holding || now - up.at() > getConfig().longestMillis) {
        raised.remove(p.uuid());
        fold(p, up);
        long foldCooldown = byLevel(getConfig().foldCooldownMillisByLevel, getActiveLevel(p));
        nextRaise.put(p.uuid(), now + foldCooldown);
        HudStatus.cooldown(p, this, foldCooldown);
      }
      return;
    }
    ItemRef stack = p.inventory().mainHand();
    if (holding && now >= nextRaise.getOrDefault(p.uuid(), 0L) && ArchitectBuilds.placedState(stack) != null) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    ItemRef stack = p.inventory().mainHand();
    if (ArchitectBuilds.placedState(stack) == null) {
      return Outcome.MISSED;
    }
    Id type = stack.type();
    List<BlockRef> placed = new ArrayList<>();
    for (BlockRef block : front(p, byLevel(getConfig().widthByLevel, use.level()), byLevel(getConfig().heightByLevel, use.level()), 2)) {
      if (placed.size() >= stack.amount()) {
        break;
      }
      if (wall.raise(this, p, block, type)) {
        GuardFx.ghost("blocking-parapet", block.pos().toString(), p, block.location(), type, RISE, 3 + placed.size() * 2);
        placed.add(block);
      }
    }
    if (placed.isEmpty()) {
      return Outcome.MISSED;
    }
    p.inventory().setMainHand(stack.amount() > placed.size() ? stack.copyWithAmount(stack.amount() - placed.size()) : AdaptApi.platform().host().items().empty());
    raised.put(p.uuid(), new Raised(type, placed, System.currentTimeMillis()));
    fx(placed.get(0).location(), FxPriority.COMBAT, FxKind.AESTHETIC, p).sound(Sounds.BLOCK_STONE_PLACE, 0.9F, 0.8F);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    Raised up = raised.remove(e.player().uuid());
    if (up != null) {
      fold(e.player(), up);
    }
  }

  /** Takes the wall down; the blocks go back to a living player, or drop where the wall stood. */
  private void fold(@Nullable PlayerRef p, Raised up) {
    boolean alive = p != null && p.isOnline() && !p.isDead();
    int back = 0;
    for (BlockRef block : up.blocks()) {
      boolean folded = wall.lower(block, up.type());
      back += folded ? 1 : 0;
      if (folded && alive) {
        GuardFx.flyIn(AdaptApi.platform().host().items().create(up.type(), 1), block.location().add(0.5D, 0.5D, 0.5D), p);
      }
    }
    if (back <= 0) {
      return;
    }
    ItemRef refund = AdaptApi.platform().host().items().create(up.type(), back);
    if (alive) {
      CaughtArrows.give(p, refund);
      return;
    }
    BlockRef site = up.blocks().get(0);
    AdaptApi.scheduler().runAt(site.location(), () -> site.world().dropItem(site.center().position(), refund));
  }

  private record Raised(Id type, List<BlockRef> blocks, long at) {
  }

  @ConfigDescription("Holding Bastion Stance with blocks in hand raises a wall of them that folds back into your stack.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width at levels 1, 2 and 3.", impact = "Higher values cover more ground.")
    int[] widthByLevel = {2, 3, 3};
    @ConfigDoc(value = "Wall height at levels 1, 2 and 3.", impact = "Higher values stop more.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "Time after the wall folds before it can rise again at levels 1, 2 and 3, in milliseconds.", impact = "Lower values raise walls more often.")
    long[] foldCooldownMillisByLevel = {20_000L, 16_000L, 12_000L};
    @ConfigDoc(value = "Longest a wall stands before it folds on its own, in milliseconds.", impact = "Higher values hold the line longer.")
    long longestMillis = 60_000L;
  }
}
