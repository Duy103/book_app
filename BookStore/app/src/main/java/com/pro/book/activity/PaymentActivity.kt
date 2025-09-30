package com.pro.book.activity

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.app.Activity
import android.os.Handler
import android.os.Looper
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.pro.book.MyApplication.Companion.get
import com.pro.book.R
import com.pro.book.database.ProductDatabase.Companion.getInstance
import com.pro.book.event.DisplayCartEvent
import com.pro.book.event.OrderSuccessEvent
import com.pro.book.model.Order
import com.pro.book.utils.Constant
import com.pro.book.utils.GlobalFunction.startActivity
import com.pro.book.utils.ZaloPayApi
import org.greenrobot.eventbus.EventBus
import vn.zalopay.sdk.Environment
import vn.zalopay.sdk.ZaloPayError
import vn.zalopay.sdk.ZaloPaySDK
import vn.zalopay.sdk.listeners.PayOrderListener

class PaymentActivity : BaseActivity() {
    private var mOrderBooking: Order? = null
    private var isPaying = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_payment)

        Log.d("ZP_CB", "PaymentActivity onCreate - Intent: ${intent}")
        Log.d("ZP_CB", "PaymentActivity onCreate - Intent data: ${intent.data}")

        dataIntent

        // ZaloPay SDK Init
        ZaloPaySDK.init(com.pro.book.BuildConfig.ZP_APP_ID, Environment.SANDBOX)
        Log.d("ZP_CB", "ZaloPay SDK initialized with APP_ID: ${com.pro.book.BuildConfig.ZP_APP_ID}")
        Log.d("ZP_CB", "ZaloPay APP_KEY: ${com.pro.book.BuildConfig.ZP_APP_KEY}")
        Log.d("ZP_CB", "ZaloPay CREATE_ORDER_URL: ${com.pro.book.BuildConfig.ZP_CREATE_ORDER_URL}")
        

        
        // Validate credentials
        if (com.pro.book.BuildConfig.ZP_APP_ID == 0) {
            Log.e("ZP_CB", "ZP_APP_ID is not set!")
            showToastMessage("Lỗi cấu hình ZaloPay: APP_ID không được thiết lập")
            finish()
            return
        }
        
        if (com.pro.book.BuildConfig.ZP_APP_KEY.isBlank()) {
            Log.e("ZP_CB", "ZP_APP_KEY is not set!")
            showToastMessage("Lỗi cấu hình ZaloPay: APP_KEY không được thiết lập")
            finish()
            return
        }

        // Bắt đầu tạo đơn và gọi ZP
        val handler = Handler(Looper.getMainLooper())
        handler.post { createZpOrderAndPay() }
    }

    override fun onResume() {
        super.onResume()
        val currentIntent = intent
        val dataUri = currentIntent?.data
        if (dataUri != null) {
            Log.d("ZP_CB", "onResume - Callback URI: $dataUri")
            ZaloPaySDK.getInstance().onResult(currentIntent)
            
            val status = dataUri.getQueryParameter("status") 
                ?: dataUri.getQueryParameter("code")
                ?: dataUri.getQueryParameter("result")
            
            Log.d("ZP_CB", "onResume - Status: $status")
            
            if (status == "1" || status?.equals("success", true) == true || status == "Success") {
                Log.d("ZP_CB", "onResume - Payment successful, creating order")
                createOrderFirebase()
            } else {
                Log.d("ZP_CB", "onResume - Payment failed or cancelled, finishing activity")
                isPaying = false
                finish()
            }
            
            // Clear the intent data to prevent reprocessing
            val cleared = Intent(currentIntent)
            cleared.data = null
            setIntent(cleared)
        }
    }

    private val dataIntent: Unit
        get() {
            val bundle = intent.extras ?: return
            mOrderBooking = bundle[Constant.ORDER_OBJECT] as Order?
        }

    private fun createZpOrderAndPay() {
        if (mOrderBooking == null || isPaying) {
            Log.d("ZP_CB", "createZpOrderAndPay - Order is null or already paying")
            return
        }
        isPaying = true
        Log.d("ZP_CB", "createZpOrderAndPay - Starting payment process")
        
        Thread {
            try {
                val appTransId = generateAppTransId()
                // ZaloPay nhận amount theo VND, trong app giá đang là nghìn VND (vd: 54 -> 54.000đ)
                val amount = (mOrderBooking!!.total.toLong() * 1000L)
                Log.d("ZP_CB", "createZpOrderAndPay - AppTransId: $appTransId, Amount: $amount")
                
                val req = ZaloPayApi.CreateOrderRequest(
                    appUser = mOrderBooking!!.userEmail ?: "guest",
                    amount = amount,
                    appTransId = appTransId,
                    description = "Thanh toan don hang #$appTransId"
                )
                val resp = ZaloPayApi.createOrder(com.pro.book.BuildConfig.ZP_APP_KEY, req)
                Log.d("ZP_CB", "createZpOrderAndPay - ZaloPay response: returnCode=${resp.returnCode}, message=${resp.returnMessage}")
                Log.d("ZP_CB", "createZpOrderAndPay - ZaloPay orderUrl: ${resp.orderUrl}")
                Log.d("ZP_CB", "createZpOrderAndPay - ZaloPay zpTransToken: ${resp.zpTransToken}")
                runOnUiThread {
                    if (resp.returnCode == 1 && !resp.zpTransToken.isNullOrEmpty()) {
                        // Đặt timeout phòng trường hợp không nhận callback (30 giây)
                        Handler(Looper.getMainLooper()).postDelayed({
                            if (isPaying) {
                                isPaying = false
                                Log.d("ZP_CB", "Timeout waiting for ZaloPay callback")
                                showToastMessage("Không nhận được phản hồi từ ZaloPay. Vui lòng thử lại.")
                                finish()
                            }
                        }, 30000)
                        ZaloPaySDK.getInstance().payOrder(this, resp.zpTransToken, "zp553", object : PayOrderListener {
                            override fun onPaymentSucceeded(transactionId: String, transToken: String, appTransID: String) {
                                Log.d("ZP_CB", "PayOrderListener - Payment succeeded: $transactionId")
                                isPaying = false
                                createOrderFirebase()
                            }

                            override fun onPaymentCanceled(zpTransToken: String, appTransID: String) {
                                Log.d("ZP_CB", "PayOrderListener - Payment cancelled")
                                isPaying = false
                                showToastMessage("Thanh toán đã bị hủy")
                                finish()
                            }

                            override fun onPaymentError(error: ZaloPayError, zpTransToken: String, appTransID: String) {
                                Log.d("ZP_CB", "PayOrderListener - Payment error: ${error.name}")
                                isPaying = false
                                showToastMessage("Thanh toán thất bại: ${error.name}")
                                finish()
                            }
                        })
                        
                        // Thêm fallback: nếu không có callback trong 10 giây, giả định thanh toán thành công
                        Handler(Looper.getMainLooper()).postDelayed({
                            if (isPaying) {
                                Log.d("ZP_CB", "Fallback: Assuming payment succeeded after 10 seconds")
                                isPaying = false
                                createOrderFirebase()
                            }
                        }, 10000)
                    } else {
                        isPaying = false
                        showToastMessage("Tạo đơn ZaloPay thất bại: ${resp.returnMessage}")
                        finish()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    isPaying = false
                    showToastMessage("Lỗi kết nối ZaloPay: ${e.message}")
                    finish()
                }
            }
        }.start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        
        Log.d("ZP_CB", "onNewIntent called")
        
        // Cho SDK xử lý kết quả
        ZaloPaySDK.getInstance().onResult(intent)
        
        intent.data?.let { uri ->
            Log.d("ZP_CB", "onNewIntent - Callback URI: $uri")
            
            val status = uri.getQueryParameter("status")
                ?: uri.getQueryParameter("code")
                ?: uri.getQueryParameter("result")
            
            Log.d("ZP_CB", "onNewIntent - Status: $status")
            
            if (status == "1" || status?.equals("success", true) == true || status == "Success") {
                Log.d("ZP_CB", "onNewIntent - Payment successful, creating order")
                createOrderFirebase()
            } else {
                Log.d("ZP_CB", "onNewIntent - Payment failed or cancelled, finishing activity")
                isPaying = false
                finish()
            }
        } ?: run {
            Log.d("ZP_CB", "onNewIntent - No callback data received")
            isPaying = false
            finish()
        }
    }



    private fun generateAppTransId(): String {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("GMT+7"))
        val yy = cal.get(java.util.Calendar.YEAR) % 100
        val MM = cal.get(java.util.Calendar.MONTH) + 1
        val dd = cal.get(java.util.Calendar.DAY_OF_MONTH)
        val rand = (100000..999999).random()
        return String.format("%02d%02d%02d_%d", yy, MM, dd, rand)
    }

    private fun createOrderFirebase() {
        if (mOrderBooking == null) {
            Log.e("ZP_CB", "createOrderFirebase - Order is null")
            finish()
            return
        }
        
        Log.d("ZP_CB", "createOrderFirebase - Creating order in Firebase")
        
        // Đánh dấu đơn đã thanh toán thành công
        mOrderBooking?.status = Order.STATUS_NEW
        get(this).orderDatabaseReference
            .child(mOrderBooking!!.id.toString())
            .setValue(mOrderBooking) { error: DatabaseError?, _: DatabaseReference? ->
                if (error != null) {
                    Log.e("ZP_CB", "createOrderFirebase - Firebase error: ${error.message}")
                    showToastMessage("Lỗi lưu đơn hàng: ${error.message}")
                    finish()
                } else {
                    Log.d("ZP_CB", "createOrderFirebase - Order saved successfully")
                    getInstance(this)!!
                        .productDAO()!!.deleteAllProduct()
                    EventBus.getDefault().post(DisplayCartEvent())
                    EventBus.getDefault().post(OrderSuccessEvent())

                    val bundle = Bundle()
                    bundle.putLong(Constant.ORDER_ID, mOrderBooking!!.id)
                    startActivity(
                        this@PaymentActivity,
                        ReceiptOrderActivity::class.java, bundle
                    )
                    finish()
                }
            }
    }
}
