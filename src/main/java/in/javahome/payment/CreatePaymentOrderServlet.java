package in.javahome.payment;

import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@WebServlet("/api/payment/create-order")
public class CreatePaymentOrderServlet extends HttpServlet {
    private static final Map<Integer,Integer> PRICES=new HashMap<Integer,Integer>();
    static {
        PRICES.put(1,749900); PRICES.put(2,1249900); PRICES.put(3,449900); PRICES.put(4,659900);
        PRICES.put(5,529900); PRICES.put(6,1049900); PRICES.put(7,829900); PRICES.put(8,399900);
    }
    protected void doPost(HttpServletRequest req,HttpServletResponse res)throws ServletException,IOException{
        res.setContentType("application/json");res.setCharacterEncoding("UTF-8");
        String key=System.getenv("RAZORPAY_KEY_ID"),secret=System.getenv("RAZORPAY_KEY_SECRET");
        if(key==null||key.trim().isEmpty()||secret==null||secret.trim().isEmpty()){
            res.setStatus(503);res.getWriter().write(new JSONObject().put("error","Payment gateway is not configured. Set RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET on Tomcat.").toString());return;
        }
        try{
            StringBuilder raw=new StringBuilder();BufferedReader reader=req.getReader();String line;
            while((line=reader.readLine())!=null&&raw.length()<10000)raw.append(line);
            if(raw.length()>=10000)throw new IllegalArgumentException("Cart request is too large.");
            JSONObject request=new JSONObject(raw.toString());
            String customerEmail=request.optString("email","").trim();
            if(!customerEmail.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))throw new IllegalArgumentException("Enter a valid email address for your payment receipt.");
            String customerPhone=request.optString("phone","").trim();
            if(!customerPhone.isEmpty()){
                HttpSession current=req.getSession(false);
                if(current==null||!customerPhone.equals(current.getAttribute("nexusVerifiedPhone")))throw new IllegalArgumentException("Verify your mobile number with the SMS code before paying.");
            }
            JSONArray items=request.optJSONArray("items");
            if(items==null||items.length()==0||items.length()>8)throw new IllegalArgumentException("Your cart is empty or invalid.");
            int total=0;Map<Integer,Integer> checked=new HashMap<Integer,Integer>();
            for(int i=0;i<items.length();i++){
                JSONObject item=items.getJSONObject(i);int id=item.getInt("id"),qty=item.getInt("quantity");
                Integer price=PRICES.get(id);
                if(price==null||qty<1||qty>20||checked.containsKey(id))throw new IllegalArgumentException("A cart item is invalid.");
                total=Math.addExact(total,Math.multiplyExact(price,qty));checked.put(id,qty);
            }
            if(total<100||total>50000000)throw new IllegalArgumentException("Order total is outside the permitted range.");
            RazorpayClient client=new RazorpayClient(key,secret);
            String receipt="nexus_"+UUID.randomUUID().toString().replace("-","").substring(0,24);
            JSONObject input=new JSONObject().put("amount",total).put("currency","INR").put("receipt",receipt).put("notes",new JSONObject().put("store","NexusShop"));
            Order order=client.orders.create(input);String orderId=order.get("id");
            HttpSession session=req.getSession(true);
            @SuppressWarnings("unchecked") Map<String,Integer> orders=(Map<String,Integer>)session.getAttribute("nexusPaymentOrders");
            if(orders==null){orders=new HashMap<String,Integer>();session.setAttribute("nexusPaymentOrders",orders);}
            synchronized(orders){orders.put(orderId,total);}
            @SuppressWarnings("unchecked") Map<String,String> emails=(Map<String,String>)session.getAttribute("nexusPaymentEmails");
            if(emails==null){emails=new HashMap<String,String>();session.setAttribute("nexusPaymentEmails",emails);}
            synchronized(emails){emails.put(orderId,customerEmail);}
            res.getWriter().write(new JSONObject().put("keyId",key).put("orderId",orderId).put("amount",total).put("currency","INR").toString());
        }catch(IllegalArgumentException e){res.setStatus(400);res.getWriter().write(new JSONObject().put("error",e.getMessage()).toString());}
        catch(Exception e){getServletContext().log("Unable to create Razorpay order",e);res.setStatus(502);res.getWriter().write(new JSONObject().put("error","Unable to start payment. Please try again.").toString());}
    }
}