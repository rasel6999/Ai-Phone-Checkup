package com.macwap.phonecheck.ai

import android.content.Context
import android.os.Build
import com.macwap.phonecheck.check.DeviceInfo
import com.macwap.phonecheck.report.Report

/** What the AI is told. Plain, careful, short answers for an ordinary buyer. */
object Prompts {

  const val SYSTEM = "You help an ordinary person decide whether to buy a used phone. " +
    "You get the results of a software test that ran on the phone. Explain in short, plain words. " +
    "Words like 'likely replaced' in the results are hints, not proof, so never state them as certain. " +
    "If something was not tested, say so instead of guessing. Answer in the language of the question, English by default."

  fun context(c: Context): String {
    return buildString {
      appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
      appendLine("RAM ${DeviceInfo.gb(DeviceInfo.ramBytes(c))}, storage ${DeviceInfo.gb(DeviceInfo.storageBytes().first)} (usable size, real size is the next step up)")
      appendLine()
      append(Report.fullText(""))
    }
  }

  const val EXPLAIN = "Explain this test result for the buyer in 5 short bullet points: what is good, what is wrong or uncertain, " +
    "and end with one line: buy, buy with care, or better not to buy, and why."

  const val PRICE = "Estimate a fair used price for this phone in Oman, in OMR, as a range (low to high). " +
    "Take the model, memory and the problems found into account. Say in one line what lowers the price most. " +
    "Say clearly that this is an estimate and market prices change."

  const val PHOTO = "This is a photo of the phone being checked. Look for cracks, scratches, dents, bent frame, " +
    "screen burn-in, lifted screen, missing screws or signs of opening. List what you see in short bullet points " +
    "and say how serious each is. If the photo is unclear, say what photo to take instead."
}
