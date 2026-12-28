package testkit;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;

/** The account screen of a mod that nobody has heard of. */
@SuppressWarnings("unchecked")
final class LoginScreen extends Screen {
    private TextFieldWidget password;
    static String entered = "";

    @Override
    public void init() {
        password = new TextFieldWidget(this, textRenderer, width / 2 - 100, height / 2, 200, 20, "");
        password.focused = true;
        password.setMaxLength(32);
        buttons.add(new ButtonWidget(7, width / 2 - 100, height / 2 + 40, "Log in"));
    }

    @Override
    protected void keyPressed(char character, int keyCode) {
        password.keyPressed(character, keyCode);
        entered = password.getText();
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        button.text = "Log in as " + entered; // a label is not safe either
        minecraft.setScreen(null);
    }

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        renderBackground();
        password.render();
        super.render(mouseX, mouseY, delta);
    }
}
