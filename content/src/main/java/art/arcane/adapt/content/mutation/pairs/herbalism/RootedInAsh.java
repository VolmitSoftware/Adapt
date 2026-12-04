package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Herbalism leading Nether, third ability: Rooted Footing softens falls on nylium and soul ground for less food. */
public final class RootedInAsh extends PairAbility<RootedInAsh.Config> {
  private static final Set<Id> ASH_GROUND = Set.of(Id.minecraft("crimson_nylium"), Id.minecraft("warped_nylium"),
      Id.minecraft("soul_soil"), Id.minecraft("soul_sand"));

  public RootedInAsh(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_soil"));
    requires(HerbalismRootedFooting.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(1D - byLevel(getConfig().foodCostByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || !ASH_GROUND.contains(standingOn(player).type())) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  /** The block under the player's feet; soul sand is short, so feet resting on it stand inside its own cell. */
  private static BlockRef standingOn(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    return ASH_GROUND.contains(feet.type()) ? feet : feet.relative(0, -1, 0);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    HerbalismRootedFooting footing = PairAbility.owned(HerbalismRootedFooting.ID, HerbalismRootedFooting.class);
    if (e == null || e.damage() <= 0D || footing == null || !footing.isEnabled()) {
      return Outcome.MISSED;
    }
    int footingLevel = footing.getActiveLevel(player);
    if (footingLevel <= 0 || !footing.preferenceEnabled(player, HerbalismRootedFooting.FALL)) {
      return Outcome.MISSED;
    }
    double foodPerDamage = getConfig().foodPerDamage * byLevel(getConfig().foodCostByLevel, use.level());
    double cap = e.damage() * footing.getFallAbsorb(footingLevel);
    int usable = Math.min(player.foodLevel(), (int) Math.ceil(cap * foodPerDamage));
    if (usable <= 0 || foodPerDamage <= 0D
        || (footing.preferenceEnabled(player, HerbalismRootedFooting.FOOD_RESERVE) && player.foodLevel() - usable < 8)) {
      return Outcome.MISSED;
    }
    double absorbed = Math.min(cap, usable / foodPerDamage);
    player.setFoodLevel(Math.max(0, player.foodLevel() - usable));
    double left = Math.max(0D, e.damage() - absorbed);
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    HerbalismRootedFooting.roots(this, player, player.location(), new Rgb(230, 110, 40), Id.adapt("ember"),
        FxPriority.COMBAT, (FxEmitter emitter) -> {
          NatureLooks.creepRig(this, player.location(), 0.3D, 1.2D, 14, Id.minecraft("soul_soil"), FxKind.AESTHETIC, player);
          emitter.particle(Particles.SOUL, 6, 0, 0.2D, 0, 0.4D, 0.02D)
              .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.5F, 0.8F);
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Rooted Footing softens falls on nylium, soul soil and soul sand, for less food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Rooted Footing's food cost a fall on Nether ground costs at levels 1, 2 and 3.", impact = "Lower values make Nether falls cheaper.")
    double[] foodCostByLevel = {0.75D, 0.6D, 0.5D};
    @ConfigDoc(value = "Food per point of fall damage softened before the reduction, as Rooted Footing charges.", impact = "Higher values cost more food per fall.")
    double foodPerDamage = 1.8D;
  }
}
