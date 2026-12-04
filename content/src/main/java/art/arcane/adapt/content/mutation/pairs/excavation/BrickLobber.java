package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Crafting, third ability: a clod packs a brick or clay ball from your inventory into its hit. A
 * brick hits hardest; a clay ball adds half as much. The clod is in the air before the swap could happen, so the item
 * is spent when it lands.
 */
public final class BrickLobber extends PairAbility<BrickLobber.Config> {
  private static final Id BRICK = Id.minecraft("brick");
  private static final Id CLAY_BALL = Id.minecraft("clay_ball");
  private final Clods.Pending pending = new Clods.Pending();

  public BrickLobber(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().brickMultiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      pending.mark(hit, 1D);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!Double.isNaN(pending.take(e)) && e.damager() instanceof PlayerRef owner) {
      fire(owner, e.entity(), e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double bonus = byLevel(getConfig().brickMultiplierByLevel, use.level()) - 1D;
    if (player.inventory().removeItem(BRICK, 1) <= 0) {
      if (player.inventory().removeItem(CLAY_BALL, 1) <= 0) {
        return Outcome.MISSED;
      }
      bonus *= getConfig().clayShare;
    }
    e.setDamage(e.damage() * (1D + bonus));
    fx(e.entity().location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.7F, 1.1F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Clods spend a brick or clay ball from your inventory to hit harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Clod damage multiplier with a brick at levels 1, 2 and 3.", impact = "Higher values make brick clods hit harder.")
    double[] brickMultiplierByLevel = {1.25D, 1.5D, 1.75D};
    @ConfigDoc(value = "Share of the brick bonus a clay ball gives.", impact = "Higher values make clay balls closer to bricks.")
    double clayShare = 0.5D;
  }
}
