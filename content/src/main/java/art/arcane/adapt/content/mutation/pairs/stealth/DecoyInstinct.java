package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.hunter.HunterStrength;
import art.arcane.adapt.content.adaptation.hunter.HunterStrengthBuff;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Hunter, second ability: the first time a mob strikes your Shadow Decoy you get Hunter's Strength as
 * if the hit were yours, at a share of its damage bonus.
 */
public final class DecoyInstinct extends PairAbility<DecoyInstinct.Config> {
  private final Map<UUID, Long> until = new ConcurrentHashMap<>();
  private final HunterStrengthBuff strength = new HunterStrengthBuff(this, until);
  private final Set<UUID> struck = ConcurrentHashMap.newKeySet();

  public DecoyInstinct(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_powder"));
    requires(HunterStrength.ID, PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    StealthKit.DecoyHit hit = StealthKit.decoyHit(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || struck.contains(hit.decoy().uuid())) {
      return;
    }
    fire(hit.owner(), hit.attacker(), hit.decoy().location(), false, hit);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    strength.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthKit.DecoyHit hit = context(StealthKit.DecoyHit.class);
    PlayerRef player = use.player();
    HunterStrength hunter = StealthKit.enabled(HunterStrength.ID, HunterStrength.class);
    int hunterLevel = hunter == null ? 0 : Mutations.level(hunter, (Adaptation<?> held) -> held.getActiveLevel(player));
    if (hit == null || hunterLevel <= 0) {
      return Outcome.MISSED;
    }
    double bonus = HunterStrengthBuff.strengthDamageBonus(hunterLevel) * byLevel(getConfig().strengthShareByLevel, use.level());
    if (!strength.apply(player, hunterLevel, getConfig().ticksPerHunterLevel, false, bonus)) {
      return Outcome.MISSED;
    }
    if (struck.size() > getConfig().maxRememberedDecoys) {
      struck.clear();
    }
    struck.add(hit.decoy().uuid());
    UnarmedFx.line("stealth/decoy_instinct", hit.decoy().uuid().toString(), player, hit.decoy().location().add(0, 1, 0),
        player.location().add(0, 1, 0), StealthFx.SHADE, 15);
    ScreenPort.current().play(player, ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_EDGE_TINT, 0.5F, 8).color(StealthFx.THREAT));
    cue(player.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("decoy_counter")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    struck.clear();
    until.clear();
    super.unregister();
  }

  @ConfigDescription("A mob striking your decoy gives you Hunter's Strength, once per decoy.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Hunter's Strength damage bonus given at levels 1, 2 and 3.", impact = "Higher values hit harder after the decoy is struck.")
    double[] strengthShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Strength time per Hunter's Strength level, in ticks, as Hunter's Strength gives.", impact = "Higher values keep the strength longer.")
    int ticksPerHunterLevel = 25;
    @ConfigDoc(value = "Decoys remembered as already struck before the record is cleared.", impact = "Bounds memory.")
    int maxRememberedDecoys = 1024;
  }
}
