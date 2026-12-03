package com.waterlevel.entity;

import jakarta.persistence.*;
import java.time.LocalDate;

/** One daily observation of the reservoir. Hibernate maps this class to table `water_record`. */
@Entity
@Table(name = "water_record")
public class WaterRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "record_date", nullable = false, unique = true)
    private LocalDate recordDate;

    @Column(name = "water_level", nullable = false)
    private Double waterLevel;     // metres
    private Double rainfall;       // mm
    private Double inflow;         // MCM/day
    private Double outflow;        // MCM/day
    private Double temperature;    // degree C
    private Double evaporation;    // mm/day

    public Long getId() { return id; }
    public LocalDate getRecordDate() { return recordDate; }
    public void setRecordDate(LocalDate recordDate) { this.recordDate = recordDate; }
    public Double getWaterLevel() { return waterLevel; }
    public void setWaterLevel(Double waterLevel) { this.waterLevel = waterLevel; }
    public Double getRainfall() { return rainfall; }
    public void setRainfall(Double rainfall) { this.rainfall = rainfall; }
    public Double getInflow() { return inflow; }
    public void setInflow(Double inflow) { this.inflow = inflow; }
    public Double getOutflow() { return outflow; }
    public void setOutflow(Double outflow) { this.outflow = outflow; }
    public Double getTemperature() { return temperature; }
    public void setTemperature(Double temperature) { this.temperature = temperature; }
    public Double getEvaporation() { return evaporation; }
    public void setEvaporation(Double evaporation) { this.evaporation = evaporation; }
}
