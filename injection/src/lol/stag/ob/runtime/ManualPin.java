package lol.stag.ob.runtime;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import com.localob.messaging.app.messaging.AppleLocation;
import com.localob.messaging.app.messaging.composer.MessageComposerState;
import com.localob.messaging.app.messaging.composer.PendingAttachment;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class ManualPin {
    private ManualPin() {}

    public static Function0<Unit> wrap(Context context, MessageComposerState state,
                                        Function0<Unit> onDone, Function0<Unit> gps) {
        return () -> {
            show(context, state, onDone, gps);
            return Unit.INSTANCE;
        };
    }

    private static void show(Context context, MessageComposerState state,
                             Function0<Unit> onDone, Function0<Unit> gps) {
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(24 * context.getResources().getDisplayMetrics().density);
        form.setPadding(padding, 0, padding, 0);
        EditText lat = coordinate(context, "Latitude (−90 to 90)");
        EditText lon = coordinate(context, "Longitude (−180 to 180)");
        form.addView(lat);
        form.addView(lon);
        AlertDialog dialog = new AlertDialog.Builder(context)
            .setTitle("Choose a map pin")
            .setMessage("Enter coordinates to attach a pin. Nothing is sent until you hit Send.")
            .setView(form)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Use GPS", (d, which) -> gps.invoke())
            .setPositiveButton("Attach pin", null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Double latitude = Coordinates.parse(lat.getText().toString(), 90);
            Double longitude = Coordinates.parse(lon.getText().toString(), 180);
            if (latitude == null) lat.setError("Enter a latitude between −90 and 90");
            if (longitude == null) lon.setError("Enter a longitude between −180 and 180");
            if (latitude == null || longitude == null) return;
            File file = null;
            try {
                // The receiving side tells a location from a contact card by this file name ending.
                file = File.createTempFile("temp-pin-", "-CL.loc.vcf", context.getCacheDir());
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(AppleLocation.INSTANCE.toVcf(latitude, longitude).getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                if (file != null) file.delete();
                lon.setError("Couldn't create the attachment. Try again.");
                return;
            }
            state.addAttachment(new PendingAttachment(file.getAbsolutePath(), "text/x-vlocation", file.getName(),
                null, null, null, null, null));
            dialog.dismiss();
            onDone.invoke();
        }));
        dialog.show();
    }

    private static EditText coordinate(Context context, String hint) {
        EditText field = new EditText(context);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        return field;
    }
}
