package lol.stag.ob.runtime;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputFilter;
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
    private static final String DEFAULT_TITLE = "Current Location";
    // Keeps the file name within the 255 byte limit in any script.
    private static final int MAX_TITLE = 60;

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
        EditText title = new EditText(context);
        title.setHint("Title (optional)");
        title.setSingleLine(true);
        title.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MAX_TITLE)});
        form.addView(lat);
        form.addView(lon);
        form.addView(title);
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
            String label = label(title.getText().toString());
            File file = null;
            try {
                // The iPhone titles the pin after the file name, and tells a location from a contact card
                // by the .loc.vcf ending. Apple names a current location CL.loc.vcf and a named place
                // after itself. Each pin gets its own folder so equal names never collide.
                File folder = File.createTempFile("pin-", "", context.getCacheDir());
                if (!folder.delete() || !folder.mkdir()) throw new IOException("no pin folder");
                file = new File(folder,
                    (DEFAULT_TITLE.equals(label) ? "CL" : label.replace('/', '-')) + ".loc.vcf");
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(titled(AppleLocation.INSTANCE.toVcf(latitude, longitude), label)
                        .getBytes(StandardCharsets.UTF_8));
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

    /** Apple's name for a current location, in place of the stock temporary name the iPhone would show. */
    public static File currentLocationFile(File stock) {
        try {
            File folder = File.createTempFile("pin-", "", stock.getParentFile());
            if (folder.delete() && folder.mkdir()) return new File(folder, "CL.loc.vcf");
        } catch (IOException e) {
            // Keep the stock name so the location still sends.
        }
        return stock;
    }

    /** The typed title on one line, or the stock name when nothing usable was typed. */
    private static String label(String typed) {
        String clean = typed.replaceAll("\\p{Cntrl}", " ").trim().replaceFirst("^[.\\s]+", "");
        return clean.isEmpty() ? DEFAULT_TITLE : clean;
    }

    private static String titled(String vcf, String label) {
        String value = label.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;");
        return vcf.replace("N:;" + DEFAULT_TITLE + ";;;", "N:;" + value + ";;;")
            .replace("FN:" + DEFAULT_TITLE, "FN:" + value);
    }

    private static EditText coordinate(Context context, String hint) {
        EditText field = new EditText(context);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        return field;
    }
}
