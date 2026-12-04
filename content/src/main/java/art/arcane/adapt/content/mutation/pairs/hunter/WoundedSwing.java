package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Hunter leading Axes, first ability: hurt axe swings carry Blood Frenzy's low-health boost, which stands in for
 * Adrenaline, into Sundering Cleave's side hits, and widen its cone as your health falls.
 */
public final class WoundedSwing extends PairAbility<WoundedSwing.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);

  public WoundedSwing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().coneWidthByLevel, level), 2) + "x", 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || arc.isCleaving(e.entity().uuid(), System.currentTimeMillis())) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null || e.damage() <= 0D) {
      return;
    }
    PlayerRef player = combat.attacker();
    if (player.health() >= player.maxHealth() || HunterKit.level(player, SunderingCleave.ID) <= 0) {
      return;
    }
    fire(player, combat.target(), null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    LivingRef primary = use.target();
    if (e == null || cleave == null || primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int cleaveLevel = cleave.getActiveLevel(player);
    double health = Math.max(0D, Math.min(1D, player.health() / player.maxHealth()));
    double widen = 1D + ((byLevel(getConfig().coneWidthByLevel, use.level()) - 1D) * (1D - health));
    double baseArc = cleave.getHalfArcDegrees(cleaveLevel);
    double radius = cleave.getRadius();
    int cap = cleave.getMaxTargets();
    double side = e.damage() * cleave.getDamageShare(cleaveLevel);
    double adrenaline = HunterKit.adrenalineBonus(player, health) * byLevel(getConfig().bonusShareByLevel, use.level());
    Set<UUID> cleaved = new HashSet<>();
    for (LivingRef target : arc.targets(player, primary, radius, baseArc, cap, false, false)) {
      cleaved.add(target.uuid());
    }
    List<LivingRef> wide = arc.targets(player, primary, radius, Math.min(getConfig().maxHalfArcDegrees, baseArc * widen),
        cap, false, false);
    long now = System.currentTimeMillis();
    int struck = 0;
    for (LivingRef target : wide) {
      double damage = cleaved.contains(target.uuid()) ? side * adrenaline : side * (1D + adrenaline);
      if (damage <= 0.01D) {
        continue;
      }
      arc.strike(target, player, damage, now, (LivingRef hit) ->
          cue(hit.location().add(0D, hit.height() * 0.6D, 0D), new FxCue(HunterPairCues.WOUNDED_SWING, FxArgs.builder().number("cone", 1.2D * widen).number("span", 90D * widen)
              .vector("direction", hit.location().position().subtract(player.location().position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
              (FxEmitter emitter) -> emitter
              .burst(Particles.CRIT, 4, 0.25D)));
      struck++;
    }
    return struck > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Override
  public void unregister() {
    arc.clear();
    super.unregister();
  }

  @ConfigDescription("Hurt axe swings add Blood Frenzy's low-health boost to Sundering Cleave's side hits and widen its cone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Blood Frenzy's low-health boost added to side hits at levels 1, 2 and 3.", impact = "Higher values make hurt side hits stronger.")
    double[] bonusShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How many times as wide Sundering Cleave's cone gets near zero health, at levels 1, 2 and 3.", impact = "Higher values catch more mobs beside the target.")
    double[] coneWidthByLevel = {1.5D, 1.75D, 2D};
    @ConfigDoc(value = "Widest half angle the widened cone may reach, in degrees.", impact = "Higher values let the cone wrap further around you.")
    double maxHalfArcDegrees = 90D;
  }
}
