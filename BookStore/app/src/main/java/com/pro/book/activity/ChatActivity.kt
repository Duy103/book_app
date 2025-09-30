package com.pro.book.activity

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.pro.book.R
import com.pro.book.adapter.ChatAdapter
import com.pro.book.model.ChatMessage
import com.pro.book.model.Product
import com.pro.book.utils.GeminiApi
import com.pro.book.utils.Constant
import com.pro.book.MyApplication.Companion.get
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.ValueEventListener
import android.widget.EditText
import android.widget.ImageView

class ChatActivity : BaseActivity() {

    private lateinit var rcv: RecyclerView
    private lateinit var input: EditText
    private lateinit var send: ImageView
    private lateinit var adapter: ChatAdapter

    private val messages = mutableListOf<ChatMessage>()
    private var productGrounding: String = ""
    private val products: MutableList<Product> = mutableListOf()
    private val productSoldCount: MutableMap<Long, Int> = mutableMapOf()
    private var lastSuggestedProducts: List<Product> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        rcv = findViewById(R.id.rcv_chat)
        input = findViewById(R.id.edt_input)
        send = findViewById(R.id.img_send)

        adapter = ChatAdapter(messages)
        rcv.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rcv.adapter = adapter

        loadProductsGrounding()
        loadOrdersStats()

        send.setOnClickListener { onSend() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { onSend(); true } else false
        }

        // Add initial greeting message from bot when opening the chat
        val greeting = "Chào bạn! Mình có thể giúp gì cho bạn được không? bạn đang tìm kiếm loại sách nào ạ?"
        adapter.add(ChatMessage(sender = "model", message = greeting))
        rcv.scrollToPosition(messages.size - 1)
    }

    private fun onSend() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        input.setText("")
        val userMsg = ChatMessage(sender = "user", message = text)
        adapter.add(userMsg)
        rcv.scrollToPosition(messages.size - 1)

        val sys = buildSystemInstruction()
        val last = messages.takeLast(6).map { m ->
            GeminiApi.Message(role = m.sender, parts = listOf(GeminiApi.Part(m.message)))
        }

        Thread {
            val dbAnswer = tryAnswerFromDb(text)
            val reply = dbAnswer ?: (GeminiApi.generateContent(systemInstruction = sys, contents = last)
                ?: "ERROR: empty response")
            runOnUiThread {
                adapter.add(ChatMessage(sender = "model", message = reply))
                rcv.scrollToPosition(messages.size - 1)
            }
        }.start()
    }

    private fun tryAnswerFromDb(query: String): String? {
        val q = query.lowercase()
        // 1) Summary/description request
        val summaryKeywords = listOf(
            "tóm tắt", "tom tat", "mô tả", "mo ta", "nội dung", "noi dung",
            "cốt truyện", "cot truyen", "giới thiệu", "gioi thieu"
        )
        if (summaryKeywords.any { q.contains(it) }) {
            // Try to find the mentioned product by name in the query
            val byName = products.firstOrNull { p ->
                val name = (p.name ?: "").lowercase()
                name.isNotEmpty() && q.contains(name)
            }
            val target = byName ?: lastSuggestedProducts.firstOrNull()
            if (target != null) {
                val desc = target.description?.trim().orEmpty()
                return if (desc.isNotEmpty()) {
                    "Mô tả về \"${target.name ?: "Sách"}\":\n$desc"
                } else {
                    "Hiện chưa có mô tả chi tiết cho \"${target.name ?: "sách này"}\". Bạn muốn mình gợi ý vài điểm nổi bật khác không?"
                }
            }
            // If we cannot resolve a specific book, ask user to clarify
            return "Bạn muốn xem tóm tắt của cuốn nào? Hãy nói tên sách giúp mình nhé."
        }
        if (q.contains("thể loại") || q.contains("the loai")) {
            if (products.isEmpty()) return null
            val cats = products.mapNotNull { it.category_name }.distinct().sorted()
            if (cats.isEmpty()) return null
            return "Hiện có các thể loại: \n- " + cats.joinToString("\n- ")
        }
        // bán chạy nhất
        if (listOf("bán chạy", "ban chay", "best seller").any { q.contains(it) }) {
            if (products.isEmpty()) return null
            val top = products.sortedByDescending { p -> productSoldCount[p.id] ?: 0 }
                .take(5)
            if (top.isEmpty()) return "Chưa có số liệu bán chạy."
            lastSuggestedProducts = top
            val lines = top.map { p ->
                val sold = productSoldCount[p.id] ?: 0
                formatProductLine(p) + " (đã bán: ${'$'}sold)"
            }
            return "Sách bán chạy nhất:\n" + lines.joinToString("\n")
        }
        // giá cao nhất
        if (listOf("giá cao nhất", "gia cao nhat", "đắt nhất", "dat nhat").any { q.contains(it) }) {
            if (products.isEmpty()) return null
            val top = products.sortedByDescending { it.realPrice }.take(5)
            lastSuggestedProducts = top
            val lines = top.map { p -> formatProductLine(p) }
            return "Sách giá cao nhất:\n" + lines.joinToString("\n")
        }
        // giá thấp nhất
        if (listOf("giá thấp nhất", "gia thap nhat", "rẻ nhất", "re nhat").any { q.contains(it) }) {
            if (products.isEmpty()) return null
            val top = products.sortedBy { it.realPrice }.take(5)
            lastSuggestedProducts = top
            val lines = top.map { p -> formatProductLine(p) }
            return "Sách giá thấp nhất:\n" + lines.joinToString("\n")
        }
        // nhiều đánh giá 5 sao
        if (listOf("5 sao", "năm sao", "nam sao").any { q.contains(it) } ||
            q.contains("nhiều đánh giá") || q.contains("nhieu danh gia")) {
            if (products.isEmpty()) return null
            fun fiveStarCount(p: Product): Int {
                val map = p.rating ?: return 0
                return map.values.count { it.rate.toInt() == 5 }
            }
            val top = products.sortedByDescending { fiveStarCount(it) }.take(5)
            lastSuggestedProducts = top
            val lines = top.map { p -> formatProductLine(p) + " (5⭐: ${'$'}{fiveStarCount(p)})" }
            return "Sách được đánh giá 5 sao nhiều:\n" + lines.joinToString("\n")
        }
        // hỏi về sách cụ thể theo tên
        if (products.isNotEmpty()) {
            val matched = products.filter { (it.name ?: "").lowercase().contains(q) }
            if (matched.isNotEmpty()) {
                lastSuggestedProducts = matched
                val lines = matched.take(5).map { p -> formatProductLine(p) }
                return lines.joinToString("\n")
            }
        }
        return null
    }

    private fun loadProductsGrounding() {
        val ref = get(this).productDatabaseReference
        ref.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val lines = mutableListOf<String>()
                for (child in snapshot.children) {
                    val p = child.getValue(Product::class.java) ?: continue
                    products.add(p)
                    val name = p.name ?: ""
                    val priceText = p.price.toString() + Constant.CURRENCY
                    val desc = p.description ?: ""
                    lines.add("- $name - $priceText : $desc")
                }
                productGrounding = lines.joinToString("\n")
            }

            override fun onCancelled(error: DatabaseError) { }
        })
    }

    private fun loadOrdersStats() {
        val ref = get(this).orderDatabaseReference
        ref.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                productSoldCount.clear()
                for (orderSnap in snapshot.children) {
                    val productsSnap = orderSnap.child("products")
                    for (prodSnap in productsSnap.children) {
                        val id = prodSnap.child("id").getValue(Long::class.java) ?: continue
                        val count = prodSnap.child("count").getValue(Int::class.java) ?: 0
                        productSoldCount[id] = (productSoldCount[id] ?: 0) + count
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun formatProductLine(p: Product): String {
        val name = p.name ?: ""
        val priceText = p.realPrice.toString() + Constant.CURRENCY
        val desc = p.description ?: ""
        return "- $name - $priceText : $desc"
    }

    private fun buildSystemInstruction(): String {
        return "Bạn là trợ lý bán hàng cho ứng dụng sách. Dưới đây là một số sản phẩm hiện có:\n" +
                productGrounding +
                "\nHãy trả lời ngắn gọn, trung thực, chỉ dùng thông tin trong danh sách sản phẩm nếu cần."
    }
}


