package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.Aim;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRuneGlyphs;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Golemancy leading Brewing, third ability: sneak and give one of your golems a potion to brew it into the golem. The
 * golem keeps that effect while it is near you.
 */
public final class BrewedRune extends PairAbility<BrewedRune.Config> {
  private Subscription brewKey = Subscription.NONE;

  private static final Rgb BREW_TINT = new Rgb(170, 90, 220);
  private static final DataKey<String> BREWS = DataKey.adapt("brewed-rune", DataCodecs.STRING);
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Map<String, Id> EFFECTS = Map.ofEntries(Map.entry("swiftness", Id.minecraft("speed")),
      Map.entry("strength", Id.minecraft("strength")), Map.entry("regeneration", Id.minecraft("regeneration")),
      Map.entry("fire_resistance", Id.minecraft("fire_resistance")), Map.entry("water_breathing", Id.minecraft("water_breathing")),
      Map.entry("invisibility", Id.minecraft("invisibility")), Map.entry("night_vision", Id.minecraft("night_vision")),
      Map.entry("leaping", Id.minecraft("jump_boost")), Map.entry("slow_falling", Id.minecraft("slow_falling")),
      Map.entry("turtle_master", Id.minecraft("resistance")));

  public BrewedRune(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().brewsByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().amplifierByLevel, level) + 1, 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> refresh(player));
      }
    }
  }

  /** Keeps every brewed golem near the player under its brews. */
  void refresh(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    int amplifier = byLevel(getConfig().amplifierByLevel, level);
    for (GolemHandle golem : Golems.near(player, getConfig().radius, (GolemHandle h) -> h.entity().data().get(BREWS) != null)) {
      MobRef body = golem.entity();
      List<Id> brews = brews(body);
      AdaptApi.scheduler().runEntity(body, () -> {
        for (Id effect : brews.subList(0, Math.min(brews.size(), byLevel(getConfig().brewsByLevel, level)))) {
          body.addEffect(EffectInstance.of(effect, getConfig().effectTicks, amplifier));
        }
      });
    }
  }

  @Override
  protected void onRuntimeActivated() {
    brewKey = BindingRoute.on(this, GolemancyDeclarations.BREWED_RUNE, this::pressed);
  }

  @Override
  public void unregister() {
    brewKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && e.hand() == Hand.MAIN_HAND && player.isSneaking() && e.clicked() instanceof MobRef body
        && BindingRoute.vanilla(player, GolemancyDeclarations.BREWED_RUNE) && brew(player, body)) {
      e.setCancelled(true);
    }
  }

  private void pressed(PlayerRef player) {
    if (Aim.entity(player) instanceof MobRef body) {
      brew(player, body);
    }
  }

  private boolean brew(PlayerRef player, MobRef body) {
    ItemRef held = player.inventory().mainHand();
    if (held == null || !POTION.equals(held.type()) || getActiveLevel(player) <= 0 || effect(held) == null) {
      return false;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    if (golem == null || !player.uuid().equals(golem.owner())) {
      return false;
    }
    fire(player, body, body.location(), false);
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    Id effect = held == null ? null : effect(held);
    if (!(use.target() instanceof MobRef body) || effect == null) {
      return Outcome.MISSED;
    }
    List<Id> brews = new ArrayList<>(brews(body));
    brews.remove(effect);
    brews.addFirst(effect);
    int keep = byLevel(getConfig().brewsByLevel, use.level());
    List<Id> kept = brews.subList(0, Math.min(brews.size(), keep));
    body.data().set(BREWS, String.join(",", kept.stream().map(Id::toString).toList()));
    if (player.gameMode() != GameMode.CREATIVE) {
      player.inventory().setMainHand(AdaptApi.platform().host().items().create(GLASS_BOTTLE));
    }
    body.addEffect(EffectInstance.of(effect, getConfig().effectTicks, byLevel(getConfig().amplifierByLevel, use.level())));
    Golems.of(body).ifPresent((GolemHandle golem) -> LayerPort.current().show(body, LayerSpec.of(GolemancyDeclarations.LAYER_RUNES)
        .value(GolemRuneGlyphs.pack(golem.state().runes())).tint(BREW_TINT).forTicks(getConfig().effectTicks)));
    cue(body.location().add(0, 1, 0), new FxCue(GolemancyDeclarations.CUE_BREW_RUNE, FxArgs.builder().color("tint", BREW_TINT)
            .number("height", body.height()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.WITCH, 12, 0.5D));
    return Outcome.INSTANT;
  }

  private static List<Id> brews(MobRef body) {
    String stored = body.data().get(BREWS);
    List<Id> brews = new ArrayList<>();
    if (stored == null || stored.isBlank()) {
      return brews;
    }
    for (String part : stored.split(",")) {
      Id effect = Id.tryParse(part);
      if (effect != null) {
        brews.add(effect);
      }
    }
    return brews;
  }

  private static Id effect(ItemRef potion) {
    Id base = potion.potionContents().map(PotionContents::potion).orElse(null);
    return base == null ? null : EFFECTS.get(base.path().replace("long_", "").replace("strong_", ""));
  }

  @ConfigDescription("Sneak and give your golem a potion: it keeps that effect while near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most brews one golem keeps at levels 1, 2 and 3.", impact = "Higher values stack more effects on a golem.")
    int[] brewsByLevel = {1, 2, 2};
    @ConfigDoc(value = "Effect amplifier of the brews at levels 1, 2 and 3; 0 is level I.", impact = "Higher values give stronger effects.")
    int[] amplifierByLevel = {0, 0, 1};
    @ConfigDoc(value = "Ticks each refresh of a brew lasts.", impact = "Higher values keep effects up a while after the golem leaves you.")
    int effectTicks = 100;
    @ConfigDoc(value = "Blocks from you within which brewed golems keep their effects.", impact = "Higher values keep effects on farther golems.")
    double radius = 24D;
  }
}
