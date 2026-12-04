package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

public class RiftVisage extends SimpleAdaptation<RiftVisage.Config> {
  public static final Id ID = Id.adapt("rift/visage");
  public static final Id ENDERMAN = Id.minecraft("enderman");
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private final RiftEndermanCalm calm = new RiftEndermanCalm(this, cooldowns(),
      (PlayerRef player) -> addStat(player, "rift.visage.stares-survived", 1));

  public RiftVisage() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("popped_chorus_fruit"));
    setInterval(1000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ender_eye"))
        .key("challenge_rift_visage_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("dragon_head"))
            .key("challenge_rift_visage_1k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_rift_visage_100", "rift.visage.stares-survived", 100, 300);
    registerMilestone("challenge_rift_visage_1k", "rift.visage.stares-survived", 1000, 1000);
  }

  @Override
  public void addStats(int level, StatLines v) {
    v.addLore(TextFormat.ITALIC + Text.key("adapt.rift.visage.lore1").resolve());
  }

  @Handle
  public void onEntityTarget(EntityTargetEvent event) {
    PlayerRef player = RiftEndermanCalm.endermanTarget(event);
    if (player == null || !hasActiveAdaptation(player) || (!masterworked(player) && !hasEnderPearl(player))) {
      return;
    }

    calm.calm(event, player);
  }

  @Override
  public void onTick() {
    calm.prune();
  }

  private boolean hasEnderPearl(PlayerRef player) {
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && item.type().equals(ENDER_PEARL)) {
        return true;
      }
    }
    return false;
  }

  public static void aversionFx(Adaptation<?> owner, EntityRef enderman, PlayerRef player) {
    Loc eye = enderman.location().add(0, 1.5, 0);
    FxArgs toward = FxArgs.builder().vector("direction", player.location().position().subtract(enderman.location().position())).build();
    Fx.cue(owner, eye, new FxCue(RiftCues.VISAGE, toward), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .burst(Particles.SMOKE, 4, 0.2)
        .sound(Sounds.ENTITY_ENDERMAN_AMBIENT, 0.3f, 0.7f));
    Fx.cue(owner, player, new FxCue(RiftCues.VISAGE, FxArgs.builder().flag("bearer", true).build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 2, 0, 1.0, 0, 0.2, 0.02));
  }

  @ConfigDescription("Prevents Endermen from becoming aggressive when you carry Enderpearls.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      initialCost = 2;
      permanent = true;
      baseCost = 2;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
