package biz.donvi.jakesRTP.commands;

import biz.donvi.jakesRTP.Messages;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.entity.Player;

import java.util.List;

final class RtpMenuDialog {
    private RtpMenuDialog() {
    }

    static void show(final Player player, final Component title, final List<CmdRtp.MenuOption> options) {
        final List<ActionButton> buttons = options.stream()
                .map(option -> ActionButton.create(option.label(), option.label(), 240,
                        DialogAction.staticAction(ClickEvent.callback(audience -> {
                            if (audience instanceof Player selected) option.onSelect().accept(selected);
                        }))))
                .toList();
        player.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .build())
                .type(DialogType.multiAction(buttons,
                        ActionButton.create(Messages.ECON_CONFIRM_DIALOG_CANCEL.format(), null, 150, null), 1))));
    }
}
