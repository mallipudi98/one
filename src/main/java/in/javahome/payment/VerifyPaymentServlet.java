package in.javahome.payment;

import com.razorpay.Payment;
import com.razorpay.RazorpayClient;
import com.razorpay.Utils;
import in.javahome.notification.EmailNotificationService;
import org.json.JSONObject;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.Map;

@WebServlet("/api/payment/verify")
public class VerifyPaymentServlet extends HttpServlet {
    protected void doPost(HttpServletRequest req,HttpServletResponse res)throws ServletException,IOException{
        res.setContentType("application/json");res.setCharacterEncoding("UTF-8");
        String key=System.getenv("RAZORPAY_KEY_ID"),secret=System.getenv("RAZORPAY_KEY_SECRET");
        if(key==null||key.trim().isEmpty()||secret==null||secret.trim().isEmpty()){
            res.setStatus(503);res.getWriter().write(new JSONObject().put("verified",false).put("error","Payment gateway is not configured.").toString());return;
        }
        try{
            StringBuilder raw=new StringBuilder();BufferedReader reader=req.getReader();String line;
            while((line=reader.readLine())!=null&&raw.length()<5000)raw.append(line);
            if(raw.length()>=5000)throw new IllegalArgumentException("Invalid payment response.");
            JSONObject payload=new JSONObject(raw.toString());
            String orderId=payload.optString("razorpay_order_id",""),paymentId=payload.optString("razorpay_payment_id",""),signature=payload.optString("razorpay_signature","");
            if(orderId.isEmpty()||paymentId.isEmpty()||signature.isEmpty())throw new IllegalArgumentException("Payment response is incomplete.");
            HttpSession session=req.getSession(false);if(session==null)throw new IllegalArgumentException("Payment session expired. Restart checkout.");
            @SuppressWarnings("unchecked") Map<String,Integer> orders=(Map<String,Integer>)session.getAttribute("nexusPaymentOrders");
            Integer expected=orders==null?null:orders.get(orderId);if(expected==null)throw new IllegalArgumentException("This payment order is not associated with your session.");
            JSONObject signatureData=new JSONObject().put("razorpay_order_id",orderId).put("razorpay_payment_id",paymentId).put("razorpay_signature",signature);
            if(!Utils.verifyPaymentSignature(signatureData,secret))throw new IllegalArgumentException("Payment signature could not be verified.");
            RazorpayClient client=new RazorpayClient(key,secret);Payment payment=client.payments.fetch(paymentId);
            String fetchedOrder=payment.get("order_id"),currency=payment.get("currency"),status=payment.get("status");
            int amount=payment.get("amount");
            if(!orderId.equals(fetchedOrder)||amount!=expected||!"INR".equals(currency))throw new IllegalArgumentException("Payment details do not match this order.");
            if(!"captured".equals(status)&&!"authorized".equals(status))throw new IllegalArgumentException("Payment is not in a successful state.");
            String customerEmail = null;
            @SuppressWarnings("unchecked") Map<String,String> emails=(Map<String,String>)session.getAttribute("nexusPaymentEmails");
            if(emails!=null){synchronized(emails){customerEmail=emails.remove(orderId);}}
            synchronized(orders){orders.remove(orderId);}
            JSONObject response=new JSONObject().put("verified",true).put("paymentStatus",status).put("paymentId",paymentId).put("emailSent",false);
            if("captured".equals(status)&&customerEmail!=null){
                try{
                    EmailNotificationService.sendOrderReceipt(customerEmail,paymentId,amount);
                    response.put("emailSent",true);
                }catch(Exception mailError){
                    getServletContext().log("Payment verified, but receipt email could not be sent",mailError);
                }
            }
            res.getWriter().write(response.toString());
        }catch(IllegalArgumentException e){res.setStatus(400);res.getWriter().write(new JSONObject().put("verified",false).put("error",e.getMessage()).toString());}
        catch(Exception e){getServletContext().log("Unable to verify Razorpay payment",e);res.setStatus(502);res.getWriter().write(new JSONObject().put("verified",false).put("error","Unable to verify payment. Contact support before retrying.").toString());}
    }
}