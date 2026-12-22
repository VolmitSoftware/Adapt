package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingRerolls;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Enchanting, third ability: an arrow or bolt that hits an enchanting table you can use reshuffles its
 * offers for you, as Offer Reroll does, for one lapis and one level.
 */
public final class RerollShot extends PairAbility<RerollShot.Config> {
  private static final ProjectileMemo<Boolean> MARKED = ProjectileMemo.create();

  public RerollShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && getActiveLevel(player) > 0) {
      MARKED.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !MARKED.has(e.projectile()) || !EnchantingRerolls.ENCHANTING_TABLE.equals(e.hitBlock().type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    MARKED.remove(e.projectile());
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef table = e.hitBlock();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (!table.world().uid().equals(player.world().uid()) || table.center().distanceSquared(player.location()) > range * range
        || !canInteract(player, table.location())) {
      return Outcome.MISSED;
    }
    if (!EnchantingRerolls.hasLapis(player, getConfig().lapisCost) || player.level() < getConfig().levelCost) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.enchanting.offer_reroll.needs")
          .withMarkup("lapis", String.valueOf(getConfig().lapisCost))
          .withMarkup("levels", String.valueOf(getConfig().levelCost)).resolve());
      FxPresets.failFizzle(this, table.location().add(0.5D, 1D, 0.5D));
      return Outcome.MISSED;
    }
    if (EnchantingRerolls.reroll(this, player, getConfig().lapisCost, getConfig().levelCost) != EnchantingRerolls.Outcome.REROLLED) {
      return Outcome.MISSED;
    }
    cue(table.location().add(0.5D, 1D, 0.5D), FxCue.of(RangedPairCues.REROLL_SHOT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 12, 0.4D).sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.6F, 1.0F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow or bolt into an enchanting table reshuffles its offers for you, as Offer Reroll does, at a lower cost.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Farthest the table may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values reroll from farther away.")
    double[] rangeByLevel = {12D, 20D, 32D};
    @ConfigDoc(value = "Lapis lazuli each reroll costs.", impact = "Higher values make rerolls dearer.")
    int lapisCost = 1;
    @ConfigDoc(value = "Experience levels each reroll costs.", impact = "Higher values make rerolls dearer.")
    int levelCost = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 10_000L, 6000L};
    }
  }
}
