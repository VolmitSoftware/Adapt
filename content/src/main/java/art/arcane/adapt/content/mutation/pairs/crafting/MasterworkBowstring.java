package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Crafting leading Ranged, third ability: bows and crossbows you craft roll Masterwork, and a Masterwork bow shoots a
 * part drawn arrow as if it had been drawn that much longer.
 */
public final class MasterworkBowstring extends PairAbility<MasterworkBowstring.Config> {
  private static final Set<Id> BOWS = Set.of(Id.minecraft("bow"), Id.minecraft("crossbow"));
  private static final Id SMITHING = Id.minecraft("block.smithing_table.use");
  private static final Id CROSSBOW_SHOOT = Id.minecraft("item.crossbow.shoot");
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef bow) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, bow, 1D, ThreadLocalRandom.current()::nextDouble) : bow);

  public MasterworkBowstring(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().drawByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!BOWS.contains(e.currentItem().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    boolean before = Forging.isMasterwork(e.currentItem());
    rolls.craft(e);
    if (!before && Forging.isMasterwork(e.currentItem())) {
      cue(player, FxCue.of(CraftingPairCues.BOWSTRING_FORGED), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.chord(SMITHING, 0.6F, 1.0F, Sounds.BLOCK_TRIPWIRE_CLICK_ON, 0.4F, 1.5F));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !Forging.isMasterwork(e.bow()) || e.force() >= 1F
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null || !(e.projectile() instanceof ProjectileRef arrow) || e.force() <= 0F) {
      return Outcome.MISSED;
    }
    double drawn = Math.min(1D, e.force() * (1D + byLevel(getConfig().drawByLevel, use.level())));
    double boost = drawn / e.force();
    Vec3 velocity = arrow.velocity().multiply(boost);
    arrow.setVelocity(velocity);
    PlayerRef player = use.player();
    boolean crossbow = Id.minecraft("crossbow").equals(e.bow().type());
    Loc origin = arrow.location();
    FxAttach snap = Fx.attach(this, player, new FxCue(CraftingPairCues.BOWSTRING_SNAP, FxArgs.builder()
        .flag("crossbow", crossbow).vector("origin", origin.position()).vector("velocity", velocity)
        .build()), FxKind.AESTHETIC, player);
    if (snap.active()) {
      AdaptApi.scheduler().runEntity(player, snap::end, 6L);
    } else {
      Vec3 ahead = velocity.lengthSquared() < 1.0E-6D ? Vec3.ZERO : velocity.normalize().multiply(1.5D);
      Fx.now(this, origin.add(ahead), FxPriority.COMBAT, FxKind.AESTHETIC, player).except(player)
          .particle(Particles.CRIT, 2, 0, 0, 0, 0.05D, 0.05D);
      Fx.now(this, origin, FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .sound(crossbow ? CROSSBOW_SHOOT : Sounds.ENTITY_ARROW_SHOOT, 0.45F, crossbow ? 1.3F : 1.35F);
    }
    return Outcome.INSTANT;
  }

  /** The extra string snap and spark are the feedback, so the shared pair voice stays quiet. */
  @Override
  public boolean quietVoice() {
    return true;
  }

  @ConfigDescription("Bows and crossbows you craft roll Masterwork, and Masterwork bows draw faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much further along a part draw counts at levels 1, 2 and 3.", impact = "Higher values make quick shots fly closer to full power.")
    double[] drawByLevel = {0.15D, 0.25D, 0.35D};
  }
}
