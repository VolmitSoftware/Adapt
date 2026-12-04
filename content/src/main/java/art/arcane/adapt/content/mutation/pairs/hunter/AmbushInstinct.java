package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterInvis;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Stealth, first ability: the invisibility Vanishing Step gives after a hit hides you fully for a
 * moment: mobs hunting you drop you and new ones cannot pick you up.
 */
public final class AmbushInstinct extends PairAbility<AmbushInstinct.Config> {
  private final Set<UUID> visible = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> hidden = playerState();

  public AmbushInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(HunterInvis.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hiddenMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && !player.hasEffect(HunterInvis.cloak())) {
      visible.add(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && visible.remove(player.uuid()) && player.hasEffect(HunterInvis.cloak())
        && HunterKit.level(player, HunterInvis.ID) > 0) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long hiddenMillis = byLevel(getConfig().hiddenMillisByLevel, use.level());
    hidden.put(player.uuid(), System.currentTimeMillis() + hiddenMillis);
    if (HudStatus.capable(player.uuid())) {
      HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), hiddenMillis);
    }
    double radius = getConfig().dropRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
        }
      }
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(HunterPairCues.AMBUSH), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.SMOKE, 8, 0.4D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    LivingRef target = e.target();
    Long until = target instanceof PlayerRef ? hidden.get(target.uuid()) : null;
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      hidden.remove(target.uuid(), until);
      return;
    }
    e.setCancelled(true);
  }

  @ConfigDescription("Vanishing Step's invisibility after a hit makes mobs drop you and keeps new ones off you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long mobs cannot pick you up at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hide you longer.")
    long[] hiddenMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "How far around you hunting mobs drop you, in blocks.", impact = "Higher values shake off mobs farther away.")
    double dropRadius = 24D;
  }
}
