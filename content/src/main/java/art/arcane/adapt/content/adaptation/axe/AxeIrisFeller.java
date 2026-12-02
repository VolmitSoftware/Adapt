/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.integration.TreeFelling;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

public class AxeIrisFeller extends SimpleAdaptation<AxeIrisFeller.Config> {
  public static final Id ID = Id.adapt("axe/iris_feller");
  private static final BlockFace[] NEIGHBOURS = {BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST, BlockFace.DOWN};
  private static final int CRACK_STAGE = 6;
  private static final int CRACK_TICKS = 10;
  private static final int POUR_TICKS = 10;
  private final Map<UUID, IrisFellerRunHooks> activeRuns = playerState();
  private final Cooldowns activationCooldown = cooldowns();
  private Subscription keys = Subscription.NONE;

  public AxeIrisFeller() {
    super(ID);
    registerConfiguration(AxeIrisFeller.Config.class);
    setLocalizationKey("adapt.axe.iris_feller");
    setIcon(Id.minecraft("netherite_axe"));
    setInterval(6127);
  }

  static int durabilityPreservationChance(int level) {
    return switch (Math.max(1, Math.min(level, 3))) {
      case 1 -> 0;
      case 2 -> 25;
      case 3 -> 75;
      default -> throw new IllegalStateException("Unexpected Iris Feller level");
    };
  }

  @Override
  protected void onRuntimeActivated() {
    keys = BindingRoute.on(this, AxesDeclarations.Bindings.VEINMINE, this::stopRun);
  }

  @Override
  public void unregister() {
    keys.cancel();
    keys = Subscription.NONE;
    super.unregister();
  }

  @Handle
  public void on(PlayerToggleSneakEvent event) {
    if (event.isSneaking() && BindingRoute.vanilla(event.player(), AxesDeclarations.Bindings.VEINMINE)) {
      stopRun(event.player());
    }
  }

  private void stopRun(PlayerRef player) {
    IrisFellerRunHooks run = activeRuns.remove(player.uuid());
    if (run != null) {
      run.cancelled = true;
    }
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    IrisFellerRunHooks run = activeRuns.remove(player.player().uuid());
    if (run != null) {
      run.cancelled = true;
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.LATCH, AxePreferences.RESERVE, AxePreferences.WORK);
  }

  @Override
  public void addStats(int level, StatLines element) {
    statLore(element, TextFormat.GREEN, "", durabilityPreservationChance(level) + "%", 1);
    element.addLore(TextFormat.ITALIC + Text.key("adapt.axe.iris_feller.lore2").resolve());
    element.addLore(TextFormat.ITALIC + Text.key("adapt.axe.iris_feller.lore3").resolve());
    statLore(element, TextFormat.YELLOW, "* ", getHungerCost(), 4);
    statLore(element, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(), 1), 5);
    element.addLore(TextFormat.ITALIC + Text.key("adapt.axe.iris_feller.lore6").resolve());
    element.addLore(TextFormat.ITALIC + Text.key("adapt.axe.iris_feller.lore7").resolve());
  }

  /**
   * Each log Iris erodes during a run pops in woodchips, and the logs touching it take a crack, so the erosion reads
   * as a wave climbing the tree.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void onEroded(BlockBreakEvent event) {
    PlayerRef player = event.player();
    if (event.isCancelled() || !activeRuns.containsKey(player.uuid()) || !Integrations.isFellingBreak(event)) {
      return;
    }
    BlockRef log = event.block();
    AxeFidelity.cue(this, log.center(), AxesDeclarations.CUE_IRIS_POP, FxArgs.builder().id("block", log.type()).build(),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, () -> {
        });
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player)) {
      return;
    }
    for (BlockFace face : NEIGHBOURS) {
      BlockRef next = log.relative(face);
      if (ItemKinds.isLog(next.type())) {
        Loc at = next.location();
        marks.crack(getId().toString(), "erode-" + at.blockX() + ":" + at.blockY() + ":" + at.blockZ(), player,
            new Loc(at.world(), at.blockX(), at.blockY(), at.blockZ()), CRACK_STAGE, CRACK_TICKS);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent event) {
    if (event.isCancelled()) {
      return;
    }

    BlockRef block = event.block();
    if (VEIN_MINED.get(block) || Integrations.isFellingBreak(event)) {
      return;
    }

    PlayerRef player = event.player();
    if (!meetsTrigger(player) || !Integrations.isTreeBlock(block)) {
      return;
    }

    Adaptation.BlockActionContext context = resolveBlockBreakContext(player, block.location(), null, true);
    if (context == null) {
      return;
    }

    int level = context.level();
    UUID playerId = player.uuid();
    long cooldownMillis = getCooldownMillis();
    if (!activationCooldown.isReady(playerId, cooldownMillis)) {
      return;
    }

    int hungerCost = getHungerCost();
    if (!preference(player, AxePreferences.RESERVE).permits(player.foodLevel() - hungerCost)) {
      return;
    }

    Integrations.fellTree(
        event,
        durabilityPreservationChance(level),
        new IrisFellerRunHooks(new RunCost(player, playerId, hungerCost, cooldownMillis))
    );
  }

  @Override
  public boolean isEnabled() {
    return Integrations.treeFellingAvailable() && super.isEnabled();
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.hungerCost = Math.max(0, Math.min(20, loadedConfig.hungerCost));
    loadedConfig.cooldownSeconds = Math.max(0, loadedConfig.cooldownSeconds);
  }


  private boolean meetsTrigger(PlayerRef player) {
    ItemRef tool = player.inventory().mainHand();
    return (BindingRoute.vanilla(player, AxesDeclarations.Bindings.VEINMINE) ? player.isSneaking() : BindingRoute.down(player, AxesDeclarations.Bindings.VEINMINE))
        && ItemKinds.isAxe(tool);
  }

  private int getHungerCost() {
    return Math.max(0, Math.min(20, getConfig().hungerCost));
  }

  private long getCooldownMillis() {
    return cooldownMillis(getConfig().cooldownSeconds);
  }

  static long cooldownMillis(int cooldownSeconds) {
    return Math.max(0L, (long) cooldownSeconds * 1000L);
  }

  @ConfigDescription("Sneak to fell an Iris tree, then keep sneaking with the original axe held while each successfully eroded log consumes hunger and the accepted run starts a cooldown.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Hunger points reserved for each log and consumed only after that log is successfully eroded.", impact = "Higher values make the run stop sooner when hunger cannot fund the next log; failed removals clear the reservation without changing food and 0 disables the cost.")
    int hungerCost = 2;
    @ConfigDoc(value = "Cooldown in seconds after Iris accepts a tree-felling request.", impact = "Higher values space accepted tree-felling activations farther apart; 0 disables the cooldown.")
    int cooldownSeconds = 30;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      maxLevel = 3;
      initialCost = 3;
    }
  }

  private final class IrisFellerRunHooks implements TreeFelling {
    private final RunCost cost;
    private int reservedHunger;
    private int committedLogs;
    private boolean cancelled;
    private final boolean latched;

    private IrisFellerRunHooks(RunCost cost) {
      this.cost = cost;
      latched = preferenceEnabled(cost.player(), AxePreferences.LATCH);
    }

    @Override
    public void onActivationAccepted() {
      activeRuns.put(cost.playerId(), this);
      if (cost.cooldownMillis() > 0L) {
        activationCooldown.mark(cost.playerId(), cost.cooldownMillis());
      }
    }

    @Override
    public boolean requiresSneaking() {
      return !latched;
    }

    @Override
    public boolean reserveLogCost() {
      if (cancelled || activeRuns.get(cost.playerId()) != this || getActiveLevel(cost.player()) <= 0
          || (preference(cost.player(), AxePreferences.WORK) != CommonPreferences.Scale.FULL
          && committedLogs >= (preference(cost.player(), AxePreferences.WORK) == CommonPreferences.Scale.HALF ? 128 : 64))
          || !preference(cost.player(), AxePreferences.RESERVE).permits(cost.player().foodLevel() - cost.hungerCost())
          || reservedHunger > 0) {
        return false;
      }
      if (cost.hungerCost() == 0) {
        return true;
      }

      if (cost.player().foodLevel() < cost.hungerCost()) {
        return false;
      }

      reservedHunger = cost.hungerCost();
      return true;
    }

    @Override
    public void commitLogCost() {
      committedLogs++;
      if (reservedHunger == 0) {
        return;
      }

      int before = cost.player().foodLevel();
      int after = Math.max(0, before - reservedHunger);
      cost.player().setFoodLevel(after);
      reservedHunger = 0;
      ScreenPort screen = ScreenPort.current();
      if (screen.renders(cost.player())) {
        screen.hud(cost.player(), HudWidgets.FOOD_POUR, FxArgs.builder().number(HudWidgets.FROM, before / 20.0D)
            .number(HudWidgets.VALUE, after / 20.0D).integer(HudWidgets.TICKS, POUR_TICKS).build());
      }
    }

    @Override
    public void refundLogCost() {
      reservedHunger = 0;
    }
  }

  private record RunCost(PlayerRef player, UUID playerId, int hungerCost, long cooldownMillis) {
  }
}
