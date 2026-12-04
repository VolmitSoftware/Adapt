package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Seaborne leading Swords, first ability: a Hydro Jet with a sword cuts the mobs it passes, and keeps going. */
public final class RiptideCut extends PairAbility<RiptideCut.Config> {
  private final SwordBleed bleed = new SwordBleed(this, (PlayerRef source, double dealt) -> {
  });

  public RiptideCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    requires(SeaborneHydroJet.ID);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().mobsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (SeaborneKit.jetted(e)) {
      jet(e.player(), e.player().velocity().normalize());
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    int level = getActiveLevel(player);
    if (level <= 0 || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    int most = byLevel(getConfig().mobsByLevel, level);
    Set<UUID> cut = new HashSet<>();
    SeaborneKit.followJet(player, getConfig().watchTicks, (int tick) -> {
      for (LivingRef mob : SeaborneKit.around(player, player.location(), getConfig().reach)) {
        if (cut.size() < most && !cut.contains(mob.uuid()) && canDamageTarget(player, mob)) {
          cut.add(mob.uuid());
          fire(player, mob, mob.location(), false);
        }
      }
      return cut.size() < most;
    });
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double sword = player.hasAttribute(Attributes.ATTACK_DAMAGE) ? player.attributeValue(Attributes.ATTACK_DAMAGE) : 1D;
    double damage = Math.max(1D, sword) * byLevel(getConfig().shareByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    bleed.start(target, player, getConfig().bleedPerPulse, SwordBleed.procCount(getConfig().bleedMillis));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.RIPTIDE_CUT,
            FxArgs.builder().vector("heading", player.velocity()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.9F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Hydro Jet with a sword in hand cuts the mobs it passes as sword hits with a Bloody Blade bleed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your sword's hit each cut deals at levels 1, 2 and 3.", impact = "Higher values make cuts hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most mobs one jet cuts at levels 1, 2 and 3.", impact = "Higher values cut through more of a crowd.")
    int[] mobsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Distance in blocks at which the jet cuts a mob, Lunge Strike's reach.", impact = "Higher values cut mobs farther from your path.")
    double reach = 2.5D;
    @ConfigDoc(value = "Ticks after the jet that mobs can still be cut.", impact = "Higher values cover longer jets.")
    int watchTicks = 12;
    @ConfigDoc(value = "Damage of each bleed pulse a cut starts; pulses land every 5 ticks.", impact = "Higher values make the bleed hurt more.")
    double bleedPerPulse = 0.5D;
    @ConfigDoc(value = "How long the bleed lasts, in milliseconds.", impact = "Higher values make the bleed last longer.")
    long bleedMillis = 2_000L;
  }
}
