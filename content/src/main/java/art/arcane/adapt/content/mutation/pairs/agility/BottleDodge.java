package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Brewing, third ability: while you sprint, Untouchable can make a thrown potion miss you too, the
 * bottle bursting behind you instead, and harmful brews you know from Witch's Shelf are dodged more often.
 */
public final class BottleDodge extends PairAbility<BottleDodge.Config> {
  private static final Id CUE = Id.adapt("agility/bottle_dodge");
  private static final Set<Id> KNOWN = Set.of(Id.minecraft("blindness"), Id.minecraft("darkness"), Id.minecraft("wither"),
      Id.minecraft("mining_fatigue"), Id.minecraft("hunger"), Id.minecraft("nausea"), Id.minecraft("slowness"),
      Id.minecraft("weakness"), Id.minecraft("poison"), Id.minecraft("instant_damage"));

  private static final Rgb SPLASH = new Rgb(128, 82, 168);

  public BottleDodge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().knownBonusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    List<PlayerRef> dodgers = new ArrayList<>();
    for (LivingRef target : e.affected().keySet()) {
      if (target instanceof PlayerRef player && player.isSprinting()
          && !(e.potion().shooter() instanceof PlayerRef thrower && thrower.uuid().equals(player.uuid()))
          && getActiveLevel(player) > 0 && ThreadLocalRandom.current().nextDouble() < chance(player, e)) {
        dodgers.add(player);
      }
    }
    for (PlayerRef player : dodgers) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    PlayerRef player = use.player();
    if (e == null || !e.affected().containsKey(player)) {
      return Outcome.MISSED;
    }
    if (e.affected().size() == 1) {
      e.setCancelled(true);
    } else {
      Set<Id> had = new HashSet<>();
      for (EffectInstance effect : player.effects()) {
        had.add(effect.type());
      }
      AdaptApi.scheduler().runEntity(player, () -> shake(player, e.effects(), had), 1L);
    }
    Vec3 back = player.location().direction().withY(0D);
    Loc burst = back.lengthSquared() <= 1.0E-4D ? player.location()
        : player.location().add(back.normalize().multiply(-getConfig().burstBehind));
    cue(burst, new FxCue(CUE, FxArgs.builder().id("ability", getId()).color("potion", potionColor(e)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.WITCH, 10, 0.6D)
        .sound(Sounds.ENTITY_WITCH_THROW, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  /** Takes the splash's effects back off the player, leaving any they already had. */
  private static void shake(PlayerRef player, List<EffectInstance> splashed, Set<Id> had) {
    for (EffectInstance effect : splashed) {
      if (!had.contains(effect.type())) {
        player.removeEffect(effect.type());
      }
    }
  }

  private double chance(PlayerRef player, PotionSplashEvent e) {
    Untouchable guard = AgilityMoves.untouchable();
    int guardLevel = AgilityMoves.level(guard, player);
    if (guardLevel <= 0) {
      return 0D;
    }
    int level = getActiveLevel(player);
    double chance = guard.getDodgeChance(guardLevel) * byLevel(getConfig().shareByLevel, level);
    if (AgilityMoves.level(PairAbility.owned(WitchsShelf.ID, WitchsShelf.class), player) > 0 && harmful(e)) {
      chance += byLevel(getConfig().knownBonusByLevel, level);
    }
    return Math.min(1D, chance);
  }

  private static Rgb potionColor(PotionSplashEvent e) {
    Rgb color = e.item().potionContents().map(PotionContents::color).orElse(null);
    return color == null ? SPLASH : color;
  }

  private static boolean harmful(PotionSplashEvent e) {
    for (EffectInstance effect : e.effects()) {
      if (KNOWN.contains(effect.type())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Sprinting lets Untouchable dodge thrown potions too, harmful known brews more often.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Untouchable's dodge chance that works on potions at levels 1, 2 and 3.", impact = "Higher values dodge more bottles.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Extra chance against harmful brews once you hold Witch's Shelf, at levels 1, 2 and 3.", impact = "Higher values dodge known poisons more often.")
    double[] knownBonusByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "How far behind you the dodged bottle bursts, in blocks.", impact = "Cosmetic: where the burst shows.")
    double burstBehind = 3D;
  }
}
