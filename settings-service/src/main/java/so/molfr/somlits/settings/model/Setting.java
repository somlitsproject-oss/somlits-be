package so.molfr.somlits.settings.model;

import java.util.List;

public class Setting {
    private final Definition definition;
    private final List<SettingValue> values;

    public Setting(Definition definition, List<SettingValue> values) {
        this.definition = definition;
        this.values = values;
    }

    public Definition getDefinition() {
        return definition;
    }

    public List<SettingValue> getValues() {
        return values;
    }
}
