package barchouse_backend.service;

import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;

import org.springframework.stereotype.Service;

@Service
public class WhatsAppService {

    private final String accountSid =
            System.getenv("TWILIO_ACCOUNT_SID");

    private final String authToken =
            System.getenv("TWILIO_AUTH_TOKEN");

    private final String fromNumber =
            System.getenv("TWILIO_WHATSAPP_FROM");

    private final String donnaNumber =
            System.getenv("DONNA_WHATSAPP_NUMBER");


    // ==========================================
    // SEND APPLICATION NOTIFICATION
    // ==========================================

    public void sendApplicationNotification(
            String applicantName,
            String applicantPhone,
            String applicantEmail,
            String residence,
            String room,
            String occupation,
            String message) {

        try {

            Twilio.init(
                    accountSid,
                    authToken
            );


            String whatsappMessage =
                    "NEW BARC HOUSE APPLICATION\n\n" +

                    "Name: " + applicantName + "\n" +
                    "Phone: " + applicantPhone + "\n" +
                    "Email: " + applicantEmail + "\n" +
                    "Occupation: " + occupation + "\n\n" +

                    "Residence: " + residence + "\n" +
                    "Room: " + room + "\n\n" +

                    "Message:\n" +
                    message;


            Message.creator(
                    new PhoneNumber(
                            "whatsapp:" + donnaNumber
                    ),
                    new PhoneNumber(
                            "whatsapp:" + fromNumber
                    ),
                    whatsappMessage
            ).create();


            System.out.println(
                    "WhatsApp application notification sent."
            );

        } catch (Exception e) {

            System.err.println(
                    "Failed to send WhatsApp notification."
            );

            e.printStackTrace();
        }
    }
}