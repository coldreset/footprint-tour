package com.footprinttour.app;

import java.io.IOException;

/** An unexpected HTTP status returned while fetching an update resource. */
final class UpdateHttpException extends IOException {
    final int status;

    UpdateHttpException(int status) {
        super("HTTP " + status);
        this.status = status;
    }
}
