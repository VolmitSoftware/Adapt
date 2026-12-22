package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterJumpBoost;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.adaptation.hunter.HunterResistance;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * Stealth leading Hunter, second ability: every hit a mob lands on your Shadow Decoy counts as a hit on you. It starts
 * Blood Frenzy when you hold it and none is running, at a share of its strength and half its hunger cost, and fires
 * your kept Struck boons, so you leave the smoke with Strength, Speed and Regeneration while nothing touched you.
 */
public final class BorrowedBruises extends PairAbility<BorrowedBruises.Config> {
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");

  private final Map<UUID, Long> lastBoons = playerState();

  public BorrowedBruises(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fermented_spider_eye"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    StealthKit.DecoyHit hit = StealthKit.decoyHit(e);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || Mutations.farmed(hit.owner(), hit.attacker())) {
      return;
    }
    fire(hit.owner(), hit.attacker(), hit.decoy().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthKit.DecoyHit hit = context(StealthKit.DecoyHit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double share = byLevel(getConfig().strengthByLevel, use.level());
    BloodFrenzy frenzy = StealthKit.enabled(BloodFrenzy.ID, BloodFrenzy.class);
    boolean started = frenzy != null && frenzy.getActiveLevel(player) > 0
        && frenzy.trigger(player, hit.attacker(), share, true);
    boolean boons = fireKept(player, hit.event().damage());
    if (!started && !boons) {
      return Outcome.MISSED;
    }
    addStat(player, "stealth.borrowed-bruises.bruises", 1);
    Loc from = hit.decoy().location().add(0, 1D, 0);
    cue(from, new FxCue(StealthDeclarations.cue("borrowed_bruises"), FxArgs.builder()
            .vector("to", player.location().position().add(0, 1D, 0)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player)
            .dustBurst(SkillMaterial.HUNTER_BLOOD, 5, 0.25D, 1.0F)
            .sound(Sounds.ENTITY_PLAYER_HURT, 0.3F, 0.7F));
    return Outcome.QUIET;
  }

  /**
   * Fires Hunter's Resistance, Jump and Luck as if the player was struck, each under its own rules, at most once per
   * cadence so a crowd on the decoy does not stack their hunger costs. Whether any of them is learned.
   */
  private boolean fireKept(PlayerRef player, double damage) {
    long now = AdaptApi.clock().millis();
    Long last = lastBoons.get(player.uuid());
    if (last != null && now - last < getConfig().boonCadenceMillis) {
      return false;
    }
    EntityDamageEvent struck = new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, MOB_ATTACK, Math.max(0D, damage),
        FinalDamage.IDENTITY);
    boolean fired = false;
    for (Adaptation<?> boon : new Adaptation<?>[]{owned(HunterResistance.ID), owned(HunterJumpBoost.ID), owned(HunterLuck.ID)}) {
      if (boon == null || !boon.isEnabled() || boon.getActiveLevel(player) <= 0) {
        continue;
      }
      switch (boon) {
        case HunterResistance resistance -> resistance.on(struck);
        case HunterJumpBoost jump -> jump.on(struck);
        case HunterLuck luck -> luck.on(struck);
        default -> {
        }
      }
      fired = true;
    }
    if (fired) {
      lastBoons.put(player.uuid(), now);
    }
    return fired;
  }

  private static Adaptation<?> owned(Id id) {
    return AdaptApi.content().adaptation(id).orElse(null);
  }

  @Override
  public void unregister() {
    lastBoons.clear();
    super.unregister();
  }

  @ConfigDescription("A mob hitting your decoy counts as a hit on you: it starts Blood Frenzy at a share of its strength and fires your kept Struck boons.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Blood Frenzy's strength a decoy hit starts it at, at levels 1, 2 and 3.", impact = "Higher values give stronger Strength, Speed and Regeneration.")
    double[] strengthByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Least time between two firings of the kept Struck boons, in milliseconds.", impact = "Lower values let a crowd on the decoy fire them more often.")
    long boonCadenceMillis = 2000L;
  }
}
