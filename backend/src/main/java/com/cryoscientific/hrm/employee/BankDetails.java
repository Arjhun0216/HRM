package com.cryoscientific.hrm.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Employee salary/payroll bank account details embedded inside Employee.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankDetails {
    private String accountNumber;
    private String bankName;
    private String branchName;
    private String ifscCode;
}
