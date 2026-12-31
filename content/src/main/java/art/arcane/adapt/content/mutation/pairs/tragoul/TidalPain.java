package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Seaborne, third ability: while you are wet, the health Will of Pain drains past your full health
 * becomes a tidal ward of absorption, up to a cap, that fades a while after it last grew.
 */
public final class TidalPain extends PairAbility<TidalPain.Config> {
  private static final String SLOT = "tidal-pain";

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final Map<UUID, Ward> wards = new ConcurrentHashMap<>();

  public TidalPain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    requires(TragoulHealing.ID);
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxWardByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || !SeaborneWet.isWet(player)) {
      return;
    }
    LivingRef attacker = OverflowHeal.attacker(e, player);
    double overflow = attacker == null ? 0D : OverflowHeal.drainOverflow(player, e, attacker);
    if (overflow <= 0D) {
      return;
    }
    if (window.open(player.uuid())) {
      if (!Mutations.farmed(player, attacker)) {
        later(player, getActiveLevel(player), overflow);
      }
      return;
    }
    fire(player, attacker, player.location(), false, new Overflow(overflow));
  }

  @Override
  public Outcome run(BlockUse use) {
    Overflow overflow = context(Overflow.class);
    PlayerRef player = use.player();
    if (overflow == null || byLevel(getConfig().maxWardByLevel, use.level()) <= held(player)) {
      return Outcome.MISSED;
    }
    later(player, use.level(), overflow.health());
    window.start(player.uuid(), getConfig().quietTicks);
    Loc chest = player.location().add(0D, 1D, 0D);
    TragoulCues.play(this, chest, TragOulDeclarations.CUE_TIDE_WARD, FxArgs.EMPTY, FxPriority.GAMEPLAY, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_CONDUIT_ACTIVATE, 0.4F, 1.5F));
    if (!LayerPort.current().available() && Looks.drawn(FxKind.AESTHETIC)) {
      Looks.shell(this, chest, 0.8D, false, 12, new Rgb(92, 190, 230), FxKind.AESTHETIC, player);
    }
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    window.clear();
    wards.clear();
    super.unregister();
  }

  /** The hit still to land would eat absorption given now, so the ward grows on the next tick. */
  private void later(PlayerRef player, int level, double health) {
    AdaptApi.scheduler().runEntity(player, () -> ward(player, level, health), 1L);
  }

  private double held(PlayerRef player) {
    Ward held = wards.get(player.uuid());
    return held == null || held.until() < System.currentTimeMillis() ? 0D : Math.min(held.points(), player.absorption());
  }

  private void ward(PlayerRef player, int level, double health) {
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    long now = System.currentTimeMillis();
    double before = held(player);
    double points = Math.min(byLevel(getConfig().maxWardByLevel, level), before + health);
    if (points <= before) {
      return;
    }
    wards.put(player.uuid(), new Ward(points, now + (getConfig().wardTicks * 50L)));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, points,
        AttributeOperation.ADD_VALUE, getConfig().wardTicks);
    player.setAbsorption(player.absorption() + (points - before));
    TragoulCues.layer(player, LayerSpec.of(TragOulDeclarations.LAYER_TIDE_WARD).value((int) Math.round(points * 10D))
        .forTicks((int) getConfig().wardTicks));
  }

  private record Overflow(double health) {
  }

  private record Ward(double points, long until) {
  }

  @ConfigDescription("While wet, Will of Pain's healing past full health becomes absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most absorption the ward holds at levels 1, 2 and 3.", impact = "Higher values store more of the drain.")
    double[] maxWardByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks the ward lasts after it last grew.", impact = "Higher values keep the absorption longer.")
    long wardTicks = 200L;
    @ConfigDoc(value = "Ticks after the ward grows in which further growth plays no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
