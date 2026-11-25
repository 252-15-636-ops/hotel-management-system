package com.hotelmanagement.model.contract;

/** Something that can receive a notification. Implemented by notification channels. */
public interface Notifiable {

    void notifyUser(String title, String message);
}
