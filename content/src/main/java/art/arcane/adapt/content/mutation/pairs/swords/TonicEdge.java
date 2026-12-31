package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.brewing.PotionRecord;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;

/**
 * Swords leading Brewing, second ability: each different beneficial effect on you that a potion gave adds sword damage,
 * and each sword kill gives those effects a little time back, never past the length the potion gave.
 */
public final class TonicEdge extends PairAbility<TonicEdge.Config> {
  /** A sword hit by the player, carried into {@link #run} as the context. */
  private record Swing(EntityDamageByEntityEvent event) {
  }

  /** A natural sword kill by the player, carried into {@link #run} as the context. */
  private record Kill(EntityDeathEvent event) {
  }

  public TonicEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perEffectByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().maxEffects, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().extendMillisByLevel, level), 0), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0 || recorded(combat.attacker()).isEmpty()) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, new Swing(e));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || recorded(killer).isEmpty()) {
      return;
    }
    fire(killer, e.entity(), e.entity().location(), Mutations.farmed(killer, e.entity()), new Kill(e));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<EffectInstance> buffs = recorded(player);
    if (buffs.isEmpty()) {
      return Outcome.MISSED;
    }
    Swing swing = context(Swing.class);
    if (swing != null) {
      int counted = Math.min(buffs.size(), getConfig().maxEffects);
      swing.event().setDamage(swing.event().damage() * (1D + counted * byLevel(getConfig().perEffectByLevel, use.level())));
      send(player, buffs, counted, false);
      return Outcome.QUIET;
    }
    if (context(Kill.class) == null) {
      return Outcome.MISSED;
    }
    int extension = (int) (byLevel(getConfig().extendMillisByLevel, use.level()) / 50L);
    boolean extended = false;
    for (EffectInstance buff : buffs) {
      PotionRecord.Entry given = PotionRecord.given(player, buff.type());
      int ticks = Math.min(given.givenTicks(), buff.durationTicks() + extension);
      if (ticks > buff.durationTicks()) {
        player.addEffect(EffectInstance.of(buff.type(), ticks, buff.amplifier()).withAmbient(buff.ambient())
            .withParticles(buff.particles()).withIcon(buff.icon()));
        extended = true;
      }
    }
    if (!extended) {
      return Outcome.MISSED;
    }
    send(player, buffs, buffs.size(), true);
    return Outcome.QUIET;
  }

  /** The beneficial effects running on {@code player} that a potion gave, at the level it gave or higher. */
  private static List<EffectInstance> recorded(PlayerRef player) {
    List<EffectInstance> buffs = new ArrayList<>();
    for (EffectInstance running : List.copyOf(player.effects())) {
      PotionRecord.Entry given = PotionRecord.given(player, running.type());
      if (given != null && !running.isInfinite() && running.amplifier() >= given.amplifier()
          && Brews.beneficial(running.type())) {
        buffs.add(running);
      }
    }
    return buffs;
  }

  private void send(PlayerRef player, List<EffectInstance> buffs, int count, boolean extended) {
    Rgb color = BrewFx.color(buffs.get(0).type());
    FxArgs args = FxArgs.builder().color("color", color).integer("count", Math.min(count, getConfig().maxEffects))
        .flag("extended", extended).build();
    cue(player.location().add(0D, 1D, 0D), new FxCue(SwordsPairCues.TONIC_EDGE, args), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter emitter) -> emitter.particle(Particles.dust(color, 0.8F), 4, 0.2D, 0.4D, 0.2D, 0D, 0D));
  }

  @ConfigDescription("Each beneficial potion effect on you adds sword damage; sword kills give those effects time back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword damage each counted potion effect adds at levels 1, 2 and 3, as a share.", impact = "Higher values make every buff worth more damage.")
    double[] perEffectByLevel = {0.06D, 0.08D, 0.10D};
    @ConfigDoc(value = "Most different potion effects that add damage.", impact = "Higher values let a long buff list add more damage.")
    int maxEffects = 5;
    @ConfigDoc(value = "Time each sword kill adds to every counted effect at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep buffs running longer through a fight.")
    long[] extendMillisByLevel = {2_000L, 3_000L, 4_000L};
  }
}
