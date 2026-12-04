package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Hunter, third ability: Cleave's side hits open Blood Trails and bite deeper into trailed mobs. */
public final class SpreadingWounds extends PairAbility<SpreadingWounds.Config> {
  private static final Rgb WOUND = new Rgb(150, 20, 25);
  private static final int MAX_TRACKED = 256;
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> false);
  private final Map<UUID, Long> trailed = new ConcurrentHashMap<>();

  public SpreadingWounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beetroot"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    if (primary == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<LivingRef> side = AxesKit.cleaveTargets(arc, player, primary);
    long now = System.currentTimeMillis();
    trailed.entrySet().removeIf((Map.Entry<UUID, Long> entry) -> entry.getValue() < now);
    HunterBloodTrail trail = owned(HunterBloodTrail.ID, HunterBloodTrail.class);
    int trailLevel = trail == null || !trail.isEnabled() ? 0 : Math.max(1, AxesKit.level(player, trail));
    double extra = byLevel(getConfig().damageByLevel, use.level());
    int landed = 0;
    for (LivingRef target : side) {
      if (trailed.containsKey(target.uuid())) {
        AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, extra, player));
        landed++;
      } else if (trailLevel > 0 && target.health() <= target.maxHealth() * 0.5D && trailed.size() < MAX_TRACKED
          && trail.wounds.mark(player, target, trail.getTrailDurationTicks(trailLevel), trail.getTrackingRange(trailLevel),
          MAX_TRACKED)) {
        trailed.put(target.uuid(), now + trail.getTrailDurationTicks(trailLevel) * 50L);
        if (!AxesKit.mark(this, player, target, WOUND, false, (int) trail.getTrailDurationTicks(trailLevel))) {
          fx(target.location().add(0D, target.height() * 0.6D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
              .burst(Particles.DAMAGE_INDICATOR, 4, 0.3D);
        } else {
          Fx.attach(this, target, new FxCue(AxesDeclarations.CUE_BLOOD_GROUND_TRAIL, FxArgs.EMPTY), FxKind.AESTHETIC, player);
        }
        landed++;
      }
    }
    return landed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @Override
  public void unregister() {
    trailed.clear();
    super.unregister();
  }

  @ConfigDescription("Cleave's side hits start Blood Trails on wounded mobs and hurt mobs already on a trail more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage a cleaved mob already on a trail takes at levels 1, 2 and 3.", impact = "Higher values make trailed mobs fall faster.")
    double[] damageByLevel = {1D, 2D, 3D};
  }
}
