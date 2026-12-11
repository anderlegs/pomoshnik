@file:OptIn(ExperimentalLayoutApi::class)

package com.anderlegs.pomoshnik

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun MoneyScreen() {
    val d by Store.data.collectAsState()
    var month by remember { mutableStateOf(LocalDate.now().withDayOfMonth(1)) }
    var income by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Еда") }
    var note by remember { mutableStateOf("") }
    val (inc, out) = d.monthTotals(month)
    val list = d.monthTxs(month).sortedByDescending { it.date }
    val green = Color(Palette.green)
    val red = Color(Palette.red)

    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp)) {
        item {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Default.KeyboardArrowLeft, null) }
                Text(month.monthYear(), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Default.KeyboardArrowRight, null) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp).fillMaxWidth().card(18)) {
                Text("Остаток", color = subColor(), fontSize = 13.sp)
                Text(formatMoney(inc - out, d.currency), fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    color = if (inc - out < 0) red else MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                Row {
                    Column(Modifier.weight(1f)) {
                        Text("Доходы", color = subColor(), fontSize = 12.sp)
                        Text("▲ " + formatMoney(inc, d.currency), color = green, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Расходы", color = subColor(), fontSize = 12.sp)
                        Text("▼ " + formatMoney(out, d.currency), color = red, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().card(14)) {
                SegmentedTwo("Расход", "Доход", income, {
                    income = it; category = if (it) MoneyCats.income.first() else MoneyCats.expense.first()
                }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        amount, { v -> amount = v.filter { it.isDigit() || it == '.' || it == ',' } },
                        label = { Text("Сумма, ${d.currency}") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                FlowRow(Modifier.padding(top = 8.dp)) {
                    (if (income) MoneyCats.income else MoneyCats.expense).forEach { c ->
                        Chip(c, category == c, if (income) green else red) { category = c }
                    }
                }
                Button(
                    onClick = {
                        val v = amount.replace(',', '.').toDoubleOrNull() ?: return@Button
                        val date = if (month.withDayOfMonth(1) == LocalDate.now().withDayOfMonth(1)) LocalDate.now() else month
                        Store.addTx(Tx(income = income, amount = v, category = category, note = note.trim(), date = date.toString()))
                        amount = ""; note = ""
                    },
                    enabled = (amount.replace(',', '.').toDoubleOrNull() ?: 0.0) > 0,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp),
                ) { Text(if (income) "Добавить доход" else "Добавить расход") }
            }
        }
        val byCat = list.filter { !it.income }.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }
            .toList().sortedByDescending { it.second }
        if (byCat.isNotEmpty()) {
            item { SectionTitle("Куда ушли деньги") }
            item {
                Column(Modifier.padding(horizontal = 14.dp).fillMaxWidth().card(14)) {
                    val max = byCat.first().second
                    byCat.forEach { (c, v) ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c, fontSize = 13.sp, modifier = Modifier.width(100.dp))
                            Box(Modifier.weight(1f).height(10.dp)) {
                                Box(Modifier.fillMaxWidth((v / max).toFloat().coerceIn(0.03f, 1f)).height(10.dp)
                                    .clip(RoundedCornerShape(5.dp)).background(red.copy(alpha = 0.75f)))
                            }
                            Text(formatMoney(v, ""), fontSize = 12.sp, color = subColor(), textAlign = TextAlign.End, modifier = Modifier.width(80.dp))
                        }
                    }
                }
            }
        }
        item { SectionTitle("Операции") }
        if (list.isEmpty()) item { EmptyCard("💸", "В этом месяце пока пусто") }
        items(list, key = { it.id }) { t ->
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 3.dp).fillMaxWidth().card(12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t.category + if (t.note.isNotBlank()) " · ${t.note}" else "", fontSize = 15.sp)
                    Text(t.date.toDate().dayMonth(), fontSize = 12.sp, color = subColor())
                }
                Text((if (t.income) "+" else "−") + formatMoney(t.amount, d.currency), color = if (t.income) green else red, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = { Store.deleteTx(t.id) }) { Icon(Icons.Default.Close, "Удалить", tint = subColor()) }
            }
        }
    }
}
