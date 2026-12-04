package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Seaborne leading Unarmed, second ability: a punch that ends a full Combo Chain while wet calls Storm Strike's lightning. */
public final class ThunderKnuckle extends PairAbility<ThunderKnuckle.Config> {
  private final Map<UUID, Combo> combos = playerState();

  public ThunderKnuckle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_ingot"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().comboHits, 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player) || AbilityDamage.dealing()
        || !(e.entity() instanceof LivingRef target) || !player.inventory().mainHand().isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Combo combo = combos.get(player.uuid());
    int count = combo == null || now - combo.at() > getConfig().comboGapMillis ? 1 : combo.count() + 1;
    if (count < getConfig().comboHits) {
      combos.put(player.uuid(), new Combo(count, now));
      return;
    }
    combos.remove(player.uuid());
    if (SeaborneKit.wet(player) && SeaborneKit.stormLevel(player) > 0 && SeaborneKit.strikeable(player, target)) {
      fire(player, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    SeaborneKit.bolt(player, target, SeaborneKit.stormDamage(player));
    cue(target.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.THUNDER_FIST, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .burst(Particles.ELECTRIC_SPARK, 12, 0.4D)
        .sound(Sounds.ITEM_TRIDENT_THUNDER, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  private record Combo(int count, long at) {
  }

  @ConfigDescription("A bare-handed punch that ends a full Combo Chain in rain or water calls Storm Strike's lightning, whatever Storm Strike's count.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Punches in a row that make a full Combo Chain.", impact = "Lower values call lightning sooner.")
    int comboHits = 4;
    @ConfigDoc(value = "Longest gap between two punches of one chain, in milliseconds.", impact = "Higher values make chains easier to keep.")
    long comboGapMillis = 1_500L;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
