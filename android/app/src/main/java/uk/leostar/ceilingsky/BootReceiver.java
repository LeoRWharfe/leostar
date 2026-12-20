package uk.leostar.ceilingsky;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Opens Ceiling Sky as soon as the projector has finished starting up. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { ctx.startActivity(open); } catch (Exception ignored) { }
    }
}
