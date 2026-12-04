package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.protocol.ToastKind;
import art.arcane.adapt.engine.notification.AdvancementNotification;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.localization.catalog.CommandRuntimeMessages;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.format.C;

import static art.arcane.volmlib.util.localization.MessageArgument.trusted;

/**
 * What a player without Adapt's client or resource pack gets on masterworking a skill, beside the title of the
 * {@link MasterworkMoment}: an advancement toast, and for everyone a chat line naming the skill by its masterwork name.
 */
public final class MasterworkNotice {
  private static final Id ICON = Id.minecraft("netherite_upgrade_smithing_template");

  private MasterworkNotice() {
  }

  /** The advancement toast: the masterwork title and the emblem, without the skill's menu symbol, on the masterwork icon. */
  public static AdvancementNotification toast(Skill<?> skill) {
    SkillHost host = SkillHost.of(skill);
    return AdvancementNotification.builder()
        .icon(ICON)
        .title(SkillHost.legacyColor(skill.getColor()) + "" + C.BOLD + host.masterworkTitle() + C.RESET + " " + C.GOLD
            + SkillHost.MASTERWORK_EMBLEM)
        .description(host.masterworkPerk())
        .frameType(AdvancementFrame.GOAL)
        .kind(ToastKind.MASTERWORK)
        .skill(SkillHost.lineKey(skill))
        .group("masterwork")
        .build();
  }

  /** Sends the chat line to the player who masterworked the skill. */
  public static void tell(PlayerRef player, Skill<?> skill) {
    player.sendMessage(C.GREEN + chatLine(skill));
  }

  /** The chat line: the skill under its masterwork name. */
  public static String chatLine(Skill<?> skill) {
    return AdaptLanguage.text(CommandRuntimeMessages.MASTERWORK_CREATED, trusted("skill", SkillHost.of(skill).masterworkDisplayName(0)));
  }
}
