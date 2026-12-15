package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EndermanAttackPlayerEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;


public class StealthEnderVeil extends SimpleAdaptation<StealthEnderVeil.Config> {
  public static final Id ID = Id.adapt("stealth/enderveil");
  private final Cooldowns aggroPuffCooldown = cooldowns();
  private static final Id PLAYER = Id.minecraft("player");
  private static final Id ENDERMAN = Id.minecraft("enderman");
  private static final Id ENDERMITE = Id.minecraft("endermite");
  private static final Id SHULKER = Id.minecraft("shulker");

  public StealthEnderVeil() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.stealth.ender_veil");
    setIcon(Id.minecraft("carved_pumpkin"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_eye"))
        .key("challenge_stealth_ender_veil_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_stealth_ender_veil_200", "stealth.ender-veil.stares-survived", 200, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.GRAY + (level < 2 ? Text.key("adapt.stealth.ender_veil.lore1") : Text.key("adapt.stealth.ender_veil.lore2")).resolve());
  }

  private static boolean isMasterworkVeiled(Id type) {
    return type.equals(ENDERMITE) || type.equals(SHULKER);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void onTarget(EntityTargetEvent event) {
    LivingRef target = event.target();
    if (target == null
        || !target.type().equals(PLAYER)
        || !(target instanceof PlayerRef player)) {
      return;
    }
    if (!event.entity().type().equals(ENDERMAN)) {
      if (player.isSneaking() && isMasterworkVeiled(event.entity().type()) && getActiveLevel(player) > 0
          && masterworked(player)) {
        event.setCancelled(true);
      }
      return;
    }

    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }

    if (level > 1 || player.isSneaking()) {
      event.setCancelled(true);
      suppressAggroFx(player, event.entity());
      AdaptApi.scheduler().runEntity(player, () -> recordSuppressedAggro(player));
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void onTarget(EndermanAttackPlayerEvent event) {
    PlayerRef player = event.player();
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }

    if (level > 1 || player.isSneaking()) {
      event.setCancelled(true);
      AdaptApi.scheduler().runEntity(player, () -> recordSuppressedAggro(player));
    }
  }

  private void recordSuppressedAggro(PlayerRef player) {
    addStat(player, "stealth.ender-veil.stares-survived", 1);
  }

  private void suppressAggroFx(PlayerRef player, EntityRef enderman) {
    if (!aggroPuffCooldown.isReady(player.uuid(), 2000L)) {
      return;
    }

    aggroPuffCooldown.mark(player.uuid());
    Loc head = enderman.location().add(0, 2.0D, 0);
    cue(head, FxCue.of(StealthDeclarations.cue("ender_shimmer")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 1, 0.1D).sound(Sounds.ENTITY_ENDERMAN_AMBIENT, 0.15F, 0.9F));
  }

  @ConfigDescription("Prevent Enderman aggression without wearing a pumpkin.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 2;
      initialCost = 1;
    }
  }
}
