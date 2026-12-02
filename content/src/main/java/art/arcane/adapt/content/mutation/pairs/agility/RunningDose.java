package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RunningUse;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Brewing, first ability: a potion drunk while sprinting keeps you sprinting, one drunk at Slipstream's
 * top speed lasts longer, and from level 2 a leaping brew drunk mid sprint banks an extra mid-air charge.
 */
public final class RunningDose extends PairAbility<RunningDose.Config> {
  private static final int KEEP_SPRINT_TICKS = 40;
  private static final Id CUE_DOSE = Id.adapt("agility/running_dose");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private final Map<UUID, Long> bankedAt = playerState();
  private final Map<UUID, Boolean> banked = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, Boolean> topAtStart = playerState();
  private final RunningUse runs = new RunningUse(playerState());

  public RunningDose(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().longerByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().bankTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    if (player.isSprinting() && potion(e)) {
      ClientStatePort.current().keepSprint(player, KEEP_SPRINT_TICKS);
    }
    runs.mark(e, RunningDose::potion);
    InteractAction action = e.action();
    if ((action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK) && potion(e)) {
      topAtStart.put(player.uuid(), AgilityMoves.atTopSpeed(player));
    }
  }

  private static boolean potion(PlayerInteractEvent e) {
    return e.item() != null && POTION.equals(e.item().type());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!POTION.equals(e.item().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    boolean started = runs.take(player) != null;
    boolean topThen = Boolean.TRUE.equals(topAtStart.remove(player.uuid()));
    if (started || player.isSprinting()) {
      // The drink stops the sprint and with it Slipstream's run, so top speed is read from when the drink began.
      Drink before = new Drink(new ArrayList<>(player.effects()), (started && topThen) || AgilityMoves.atTopSpeed(player));
      AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false, before), 1L);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    boolean ground = player.isOnGround();
    Boolean before = wasOnGround.put(player.uuid(), ground);
    if (banked.isEmpty() || ground || before == null || !before || banked.remove(player.uuid()) == null) {
      return;
    }
    int charges = AgilityMoves.airCharges(player);
    if (charges > 0) {
      AgilityMoves.skyrunner().setCharges(player, charges + 1, charges);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Drink drink = context(Drink.class);
    List<EffectInstance> before = drink == null ? List.of() : drink.before();
    player.setSprinting(true);
    boolean top = drink != null && drink.top();
    int lengthened = 0;
    for (EffectInstance effect : player.effects()) {
      if (!top || effect.isInfinite() || before.contains(effect)) {
        continue;
      }
      int ticks = (int) Math.round(effect.durationTicks() * (1D + byLevel(getConfig().longerByLevel, use.level())));
      player.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      lengthened++;
    }
    long now = AgilityMoves.now();
    long bankTicks = byLevel(getConfig().bankTicksByLevel, use.level());
    if (bankTicks > 0L && player.hasEffect(JUMP_BOOST)
        && now - bankedAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) >= bankTicks
        && AgilityMoves.level(AgilityMoves.skyrunner(), player) > 0) {
      bankedAt.put(player.uuid(), now);
      banked.put(player.uuid(), true);
      lengthened++;
    }
    if (lengthened == 0) {
      return Outcome.MISSED;
    }
    cue(player, AgilityMoves.cue(CUE_DOSE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.WITCH, 6, 0.3D));
    return Outcome.INSTANT;
  }

  /** The effects a player had before the drink, and whether it was drunk at Slipstream's top speed. */
  private record Drink(List<EffectInstance> before, boolean top) {
  }

  @ConfigDescription("Potions drunk at top run speed last longer, and leaping brews bank an extra air charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much longer a potion drunk at top speed lasts at levels 1, 2 and 3, as a share.", impact = "Higher values stretch your brews further.")
    double[] longerByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Ticks between banked air charges at levels 1, 2 and 3; 0 turns the bank off.", impact = "Lower values bank charges more often.")
    long[] bankTicksByLevel = {0L, 600L, 400L};
  }
}
